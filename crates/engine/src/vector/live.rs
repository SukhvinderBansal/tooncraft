//! A line under way, outlined as it grows. Its outline (as [`outline::outline`] makes it, one
//! closed run filled by the non-zero rule) is kept as closed runs whose windings add up to it:
//! the start cap, a piece every [`PIECE`] points, the join between each two pieces, and the end
//! cap. Each run has the same points as the whole outline there, so where they meet their edges
//! cancel. A run wholly outside an area winds round none of its pixels, so drawing the line within
//! a few tiles fills only the runs near them: the cost stays the same however long the line gets
//! (outlining a long line again at each batch of pen samples held the frames up).

use crate::brush::{LineCap, LineJoin};
use crate::colour::Rgba;
use crate::geom::{IRect, Vec2};
use crate::raster::Raster;

use super::outline::{self, Knot, SAME_POINT};
use super::render::{Lay, lay};
use super::scan::{FillRule, coverage};

/// The line's points to a kept piece of its outline.
const PIECE: usize = 16;

/// A closed run of the outline, the pixels it can touch, and for a piece the knots it goes round.
#[derive(Clone, Debug)]
struct Run {
    points: Vec<Vec2>,
    bounds: IRect,
    span: Option<(usize, usize)>,
}

impl Run {
    fn new(points: Vec<Vec2>, span: Option<(usize, usize)>) -> Run {
        let bounds = super::scan::bounds(std::slice::from_ref(&points));
        Run { points, bounds, span }
    }

    fn near(&self, clip: IRect) -> bool {
        !self.bounds.intersect(clip).is_empty()
    }
}

/// A line one width throughout along points added as they come (see the module's notes).
#[derive(Clone, Debug)]
pub struct LiveLine {
    radius: f32,
    cap: LineCap,
    join: LineJoin,
    /// The points as the outline takes them: finite, none within [`SAME_POINT`] of the one before.
    knots: Vec<Knot>,
    /// The direction of each piece between two knots.
    dirs: Vec<Vec2>,
    /// The start cap, then each kept piece and the join after it.
    kept: Vec<Run>,
    /// The knot the piece not yet kept starts at.
    done: usize,
}

impl LiveLine {
    /// A line `width` wide with `cap` and `join`, as [`super::VectorShape::stroked`] draws it.
    pub fn new(width: f32, cap: LineCap, join: LineJoin) -> LiveLine {
        LiveLine {
            radius: width.max(0.0) / 2.0,
            cap,
            join,
            knots: Vec::new(),
            dirs: Vec::new(),
            kept: Vec::new(),
            done: 0,
        }
    }

    /// Whether it draws anything at all.
    fn shows(&self) -> bool {
        self.radius > 0.0 && self.radius.is_finite()
    }

    /// Adds `points` to the line's end.
    pub fn extend(&mut self, points: &[Vec2]) {
        if !self.shows() {
            return;
        }
        for p in points.iter().filter(|p| p.is_finite()) {
            if self.knots.last().is_some_and(|k| k.at.distance(*p) < SAME_POINT) {
                continue;
            }
            self.knots.push(Knot { at: *p, radius: self.radius });
            if let [.., a, b] = self.knots.as_slice() {
                self.dirs.push(outline::dir(&[*a, *b]));
            }
            if self.knots.len() == 2 {
                self.kept.push(Run::new(self.start_cap(), None));
            }
            // a piece is kept once the knot after its end is in: the join there is known
            while self.knots.len() >= self.done + PIECE + 2 {
                let (s, e) = (self.done, self.done + PIECE);
                self.kept.push(Run::new(self.piece(s, e), Some((s, e))));
                self.kept.push(Run::new(self.join_at(e), None));
                self.done = e;
            }
        }
    }

    /// The closed run round knots `s..=e`: its left edge going forward, its right edge coming
    /// back, cut square at both ends (where the joins or the caps go on).
    fn piece(&self, s: usize, e: usize) -> Vec<Vec2> {
        let mut out = Vec::with_capacity(e.saturating_sub(s) * 2 + 10);
        let (Some(knots), Some(dirs)) = (self.knots.get(s..=e), self.dirs.get(s..e)) else { return out };
        outline::side(knots, dirs, self.join, &mut out);
        let back: Vec<Knot> = knots.iter().rev().copied().collect();
        let back_dirs: Vec<Vec2> = dirs.iter().rev().map(|d| Vec2::new(-d.x, -d.y)).collect();
        outline::side(&back, &back_dirs, self.join, &mut out);
        out
    }

    /// The closed run of the join at knot `e` (between two pieces): the outline's corner on the
    /// left from the piece before to the one after, and on the right back again.
    fn join_at(&self, e: usize) -> Vec<Vec2> {
        let mut out = Vec::new();
        let (Some(&[a, k, b]), Some(&[din, dout])) =
            (self.knots.get(e.wrapping_sub(1)..=e + 1), self.dirs.get(e.wrapping_sub(1)..=e))
        else {
            return out;
        };
        // the corner as the outline makes it (what `side` puts between the knots either side)
        let corner = |knots: &[Knot], dirs: &[Vec2], out: &mut Vec<Vec2>| {
            let mut three = Vec::new();
            outline::side(knots, dirs, self.join, &mut three);
            if let Some(mid) = three.get(1..three.len().saturating_sub(1)) {
                out.extend_from_slice(mid);
            }
        };
        let (back_in, back_out) = (Vec2::new(-dout.x, -dout.y), Vec2::new(-din.x, -din.y));
        corner(&[a, k, b], &[din, dout], &mut out);
        out.push(k.at + outline::left(dout) * k.radius);
        corner(&[b, k, a], &[back_in, back_out], &mut out);
        out.push(k.at + outline::left(back_out) * k.radius);
        out
    }

    /// The start cap's closed run: from the right edge's last point round to the left edge's first.
    fn start_cap(&self) -> Vec<Vec2> {
        let (Some(&first), Some(&d)) = (self.knots.first(), self.dirs.first()) else { return Vec::new() };
        let back = Vec2::new(-d.x, -d.y);
        let mut out = vec![first.at + outline::left(back) * first.radius];
        outline::cap_at(first, back, self.cap, &mut out);
        out
    }

    /// The end cap's closed run: from the left edge's last point round to the right edge's first.
    fn end_cap(&self) -> Vec<Vec2> {
        let (Some(&last), Some(&d)) = (self.knots.last(), self.dirs.last()) else { return Vec::new() };
        let mut out = vec![last.at + outline::left(d) * last.radius];
        outline::cap_at(last, d, self.cap, &mut out);
        out
    }

    /// The closed runs that can wind round pixels within `clip` (all of them filled by the
    /// non-zero rule make the line's outline there). Pieces one after another near it go as one
    /// run round all their knots, the joins between them as the whole outline makes them: their
    /// square ends' edges would cancel, but cost the fill as much as the outline's own (a level
    /// line's edges along it cost nothing).
    pub fn outlines_within(&self, clip: IRect) -> Vec<Vec<Vec2>> {
        let mut out = Vec::new();
        if !self.shows() || clip.is_empty() {
            return out;
        }
        let last = self.knots.len().saturating_sub(1);
        match self.knots.as_slice() {
            [] => {}
            [one] => out.push(outline::disc(one.at, one.radius)),
            _ => {
                // the kept runs and the piece not yet kept, in order along the line
                let tail = Run::new(self.piece(self.done, last), Some((self.done, last)));
                let runs: Vec<&Run> = self.kept.iter().chain(std::iter::once(&tail)).collect();
                let near: Vec<bool> = runs.iter().map(|r| r.near(clip)).collect();
                let piece_near = |i: usize| runs.get(i).is_some_and(|r| r.span.is_some()) && near.get(i) == Some(&true);
                let mut stretch: Option<(usize, usize)> = None;
                for (i, r) in runs.iter().enumerate() {
                    match (r.span, near.get(i) == Some(&true)) {
                        (Some((s, e)), true) => stretch = Some((stretch.map_or(s, |(s0, _)| s0), e)),
                        (Some(_), false) => {
                            if let Some((s, e)) = stretch.take() {
                                out.push(self.piece(s, e));
                            }
                        }
                        // a join between two pieces near is in their stretch's run
                        (None, true) if !(i > 0 && piece_near(i - 1) && piece_near(i + 1)) => {
                            out.push(r.points.clone());
                        }
                        (None, _) => {}
                    }
                }
                if let Some((s, e)) = stretch {
                    out.push(if (s, e) == (self.done, last) { tail.points } else { self.piece(s, e) });
                }
                let end = self.end_cap();
                if !super::scan::bounds(std::slice::from_ref(&end)).intersect(clip).is_empty() {
                    out.push(end);
                }
            }
        }
        out
    }

    /// Lays the line in `colour` onto `target` within `clip`, over a fill of `fill`'s colour
    /// within its points closed (by the even-odd rule) when given: as
    /// [`super::VectorShape::draw_within`] draws the whole line, to the same pixels.
    pub fn draw_within(&self, target: &mut Raster, clip: IRect, colour: Rgba, fill: Option<(Rgba, &[Vec2])>) {
        if let Some((f, points)) = fill.filter(|(_, p)| p.len() >= 3) {
            lay(target, &coverage(&[points.to_vec()], FillRule::EvenOdd, clip), f, Lay::Over);
        }
        let runs = self.outlines_within(clip);
        if !runs.is_empty() {
            lay(target, &coverage(&runs, FillRule::NonZero, clip), colour, Lay::Over);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::vector::{Paint, VectorShape};

    /// Sharp turns, a run back over itself, points on top of each other and a tight loop.
    fn path() -> Vec<Vec2> {
        let turns =
            [(30.0, 150.0), (60.0, 40.0), (90.0, 160.0), (130.0, 30.0), (200.0, 170.0), (40.0, 100.0), (330.0, 90.0)];
        let mut out = Vec::new();
        for pair in turns.windows(2) {
            let (a, b) = (Vec2::new(pair[0].0, pair[0].1), Vec2::new(pair[1].0, pair[1].1));
            let n = (a.distance(b) / 3.0).ceil().max(1.0) as usize;
            out.extend((0..n).map(|i| a.lerp(b, i as f32 / n as f32)));
            out.push(out[out.len() - 1]);
        }
        out.extend((0..40).map(|i| {
            let t = i as f32 * 0.3;
            Vec2::new(300.0 + 20.0 * t.cos(), 140.0 + 20.0 * t.sin() + t)
        }));
        out
    }

    /// The pixels of `a` and `b` that differ, and by how much at most.
    fn differ(a: &Raster, b: &Raster) -> (usize, u8) {
        let (pa, pb) = (a.read_rect_any(a.bounds()), b.read_rect_any(b.bounds()));
        let mut n = 0;
        let mut most = 0;
        for (p, q) in pa.iter().zip(&pb) {
            let d = p.abs_diff(*q);
            if d > 0 {
                n += 1;
                most = most.max(d);
            }
        }
        (n, most)
    }

    /// Drawn as it grows, in any area, the line leaves the pixels the whole line drawn there does,
    /// with every cap and join, with and without a fill.
    #[test]
    fn the_line_drawn_from_its_runs_is_the_whole_line_drawn() {
        let pts = path();
        let colour = Rgba::from_rgb_hex(0x203040).with_alpha(0.8);
        let fill = Rgba::from_rgb_hex(0xC08020);
        for cap in [LineCap::Butt, LineCap::Round, LineCap::Square] {
            for join in [LineJoin::Miter, LineJoin::Round, LineJoin::Bevel] {
                for (width, filled) in [(14.0, false), (3.0, true), (40.0, false)] {
                    let mut live = LiveLine::new(width, cap, join);
                    for (k, some) in pts.chunks(5).enumerate() {
                        live.extend(some);
                        let had = ((k + 1) * 5).min(pts.len());
                        let mut whole = VectorShape::stroked(&pts[..had], colour, width, cap, join);
                        if filled {
                            whole.fill = Paint::Colour(fill);
                        }
                        // the whole picture, and a tile's worth somewhere along the line
                        let at = pts[had / 2];
                        let some_tile =
                            IRect::new(at.x as i32 - 20, at.y as i32 - 30, at.x as i32 + 44, at.y as i32 + 34);
                        for clip in [IRect::new(0, 0, 360, 220), some_tile] {
                            let (mut a, mut b) = (Raster::new(360, 220), Raster::new(360, 220));
                            whole.draw_within(&mut a, clip);
                            live.draw_within(&mut b, clip, colour, filled.then_some((fill, &pts[..had])));
                            let (n, most) = differ(&a, &b);
                            assert!(most <= 1 && n <= 4, "{cap:?} {join:?} {width} at {had}: {n} off by {most}");
                        }
                    }
                }
            }
        }
    }

    /// One point is a disc; no width, no points or points off any page draw nothing.
    #[test]
    fn a_dot_is_a_disc_and_nothing_draws_nothing() {
        let colour = Rgba::from_rgb_hex(0x000000);
        let (mut a, mut b) = (Raster::new(64, 64), Raster::new(64, 64));
        let mut live = LiveLine::new(10.0, LineCap::Round, LineJoin::Round);
        live.extend(&[Vec2::new(30.0, 30.0), Vec2::new(30.0002, 30.0)]);
        let all = b.bounds();
        live.draw_within(&mut b, all, colour, None);
        VectorShape::stroked(&[Vec2::new(30.0, 30.0)], colour, 10.0, LineCap::Round, LineJoin::Round).draw(&mut a);
        assert_eq!(differ(&a, &b), (0, 0));
        for (w, p) in
            [(0.0, Vec2::new(30.0, 30.0)), (f32::INFINITY, Vec2::new(30.0, 30.0)), (5.0, Vec2::new(f32::NAN, 1.0))]
        {
            let mut live = LiveLine::new(w, LineCap::Round, LineJoin::Round);
            live.extend(&[p, p + Vec2::new(5.0, 0.0)]);
            assert!(live.outlines_within(IRect::new(0, 0, 64, 64)).is_empty(), "{w} {p:?}");
        }
    }
}
