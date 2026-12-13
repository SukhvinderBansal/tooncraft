//! A vector line's preview while it is drawn: each batch of points redraws only the tiles its new
//! piece reaches, with the same pixels as the whole line drawn again over the picture as it was
//! (a long line redrawn whole at each batch held a phone's frames up 92-151 ms, longer the longer
//! the line got: An Algerian guy, discord).

use std::time::Instant;

use tooncraft_engine::brush::{BrushMode, BrushSettings, Dab, LineCap, LineJoin};
use tooncraft_engine::colour::Rgba;
use tooncraft_engine::geom::{IRect, Vec2};
use tooncraft_engine::raster::{Raster, TILE};

use super::{VectorKind, VectorStroke};

/// A line brush `width` wide with `cap` and `join`, Auto Fill on when `fill`.
fn brush(cap: LineCap, join: LineJoin, fill: bool) -> BrushSettings {
    BrushSettings {
        mode: BrushMode::VectorStroke,
        line_cap: cap,
        line_join: join,
        auto_fill: fill,
        ..BrushSettings::default()
    }
}

/// A picture `w` × `h` with a grey band across it and a blue square, under the line.
fn base(w: u32, h: u32) -> Raster {
    let mut r = Raster::new(w, h);
    r.paste(0, (h / 3) as i32, w, 30, &[120, 120, 120, 255].repeat((w * 30) as usize));
    r.paste(40, 20, 50, 50, &[20, 40, 200, 160].repeat(50 * 50));
    r
}

/// The line's points: round a loop that crosses itself and runs off the canvas's right edge,
/// `n` of them.
fn looping(w: f32, h: f32, n: usize) -> Vec<Vec2> {
    (0..n)
        .map(|i| {
            let t = i as f32 / n as f32 * std::f32::consts::TAU * 1.5;
            Vec2::new(w * 0.5 + w * 0.62 * t.sin(), h * 0.5 + h * 0.35 * (2.0 * t).sin())
        })
        .collect()
}

/// A zigzag back and forth across the canvas, top to bottom, `step` pixels between points.
fn zigzag(w: f32, h: f32, step: f32, n: usize) -> Vec<Vec2> {
    let rows = 12.0;
    let run = w - 200.0;
    (0..n)
        .map(|i| {
            let s = i as f32 * step;
            let row = (s / run).floor();
            let along = s - row * run;
            let x = if row as i32 % 2 == 0 { 100.0 + along } else { w - 100.0 - along };
            Vec2::new(x, 80.0 + (row % rows) * (h - 160.0) / rows)
        })
        .collect()
}

/// The picture as the line along `points` drawn whole over `base` leaves it.
fn drawn_whole(s: &VectorStroke, base: &Raster) -> Raster {
    let mut full = base.clone();
    let reach = full.reach();
    s.line(&s.points).draw_within(&mut full, reach);
    full
}

/// The pixels of `a` and `b` within `rect` that differ, and by how much at most.
fn differ(a: &Raster, b: &Raster, rect: IRect) -> (usize, u8) {
    let (pa, pb) = (a.read_rect_any(rect), b.read_rect_any(rect));
    let mut n = 0;
    let mut most = 0;
    for (p, q) in pa.as_chunks::<4>().0.iter().zip(pb.as_chunks::<4>().0) {
        let d = p.iter().zip(q).map(|(x, y)| x.abs_diff(*y)).max().unwrap_or(0);
        if d > 0 {
            n += 1;
            most = most.max(d);
        }
    }
    (n, most)
}

#[test]
fn a_vector_lines_preview_redrawn_tile_by_tile_is_the_whole_line_drawn_again() {
    let (w, h) = (300u32, 200u32);
    let cases = [
        ("round 40", LineCap::Round, LineJoin::Round, false, 40.0, 1.0),
        ("miter 12, butt", LineCap::Butt, LineJoin::Miter, false, 12.0, 1.0),
        ("square 9, bevel, half seen", LineCap::Square, LineJoin::Bevel, false, 9.0, 0.5),
        ("round 20, filled, half seen", LineCap::Round, LineJoin::Round, true, 20.0, 0.5),
    ];
    for (name, cap, join, fill, width, alpha) in cases {
        for (path, points) in [("loop", looping(w as f32, h as f32, 240)), ("corners", corners())] {
            let under = base(w, h);
            let mut layer = under.clone();
            let colour = Rgba::from_rgb_hex(0x101010).with_alpha(alpha);
            let mut s = VectorStroke::new(
                VectorKind::Line,
                &under,
                &brush(cap, join, fill),
                (colour, Rgba::from_rgb_hex(0xE0A040)),
                1.0,
                width,
            );
            let (mut worst, mut off, mut batches) = (0u8, 0usize, 0usize);
            for some in points.chunks(3) {
                let dabs: Vec<Dab> = some.iter().map(|p| Dab::round(p.x, p.y, width / 2.0)).collect();
                s.add(&dabs, &mut layer);
                let full = drawn_whole(&s, &under);
                let rect = s.line(&s.points).bounds().union(under.bounds()).intersect(under.reach());
                let (n, most) = differ(&layer, &full, rect);
                worst = worst.max(most);
                off += n;
                batches += 1;
            }
            println!(
                "{name}, {path}: {batches} batches, {off} pixels off the whole line drawn again, by {worst} at most"
            );
            assert!(worst <= 1, "{name}, {path}: a pixel off by {worst}");
            assert!(off <= batches, "{name}, {path}: {off} pixels off in {batches} batches");
        }
    }
}

/// A path of sharp turns (miters at their longest) and a straight run back over itself.
fn corners() -> Vec<Vec2> {
    let turns =
        [(30.0, 150.0), (60.0, 40.0), (90.0, 160.0), (130.0, 30.0), (200.0, 170.0), (40.0, 100.0), (330.0, 90.0)];
    let mut out = Vec::new();
    for pair in turns.windows(2) {
        let (a, b) = (Vec2::new(pair[0].0, pair[0].1), Vec2::new(pair[1].0, pair[1].1));
        let n = (a.distance(b) / 2.0).ceil().max(1.0) as usize;
        out.extend((0..n).map(|i| a.lerp(b, i as f32 / n as f32)));
    }
    out
}

/// The middle of `v` (ms), so that one batch the machine held up doesn't decide it.
fn median(v: &[f64]) -> f64 {
    let mut v = v.to_vec();
    v.sort_by(f64::total_cmp);
    match v.len() {
        0 => 0.0,
        n if n % 2 == 1 => v[n / 2],
        n => (v[n / 2 - 1] + v[n / 2]) / 2.0,
    }
}

/// A Round Line 50 px drawn across a 1920 × 1080 picture, 4 pen samples a batch (a 240 Hz pen
/// shown at 60 frames a second), 1.5 px apart, 6000 points: how long each batch takes, how many
/// of the outline's points it fills and how many of the picture's tiles it changes (each sent to
/// the GPU again), at its start and once it is long; against the whole line outlined and filled
/// within the same tiles at each batch, as the preview did before (#82: 5 ms a pen sample on the
/// PC at any length, most 16; a tablet lagged behind the pen).
#[test]
fn a_long_vector_line_costs_each_batch_about_what_a_short_one_does() {
    let (w, h) = (1920u32, 1080u32);
    let under = base(w, h);
    let mut layer = under.clone();
    let mut s = VectorStroke::new(
        VectorKind::Line,
        &under,
        &brush(LineCap::Round, LineJoin::Round, false),
        (Rgba::from_rgb_hex(0x000000), Rgba::from_rgb_hex(0xFFFFFF)),
        1.0,
        50.0,
    );
    let points = zigzag(w as f32, h as f32, 1.5, 6000);
    let tiles = |r: &Raster| -> Vec<u64> {
        let (cols, rows) = r.grid();
        (0..rows as i32)
            .flat_map(|ty| (0..cols as i32).map(move |tx| (tx, ty)))
            .map(|(tx, ty)| r.tile_version_at(tx, ty))
            .collect()
    };
    let ms = |t: Instant| t.elapsed().as_secs_f64() * 1000.0;
    let batches = points.len().div_ceil(4);
    let (start, end) = (10..60, batches - 50..batches);
    // per batch in the two stretches: its time, the outline's points it filled, the tiles it
    // changed; and the old way's time and points there
    let (mut now_ms, mut now_pts, mut old_ms, mut old_pts, mut changed) =
        ([vec![], vec![]], [vec![], vec![]], [vec![], vec![]], [vec![], vec![]], [vec![], vec![]]);
    let mut scratch = under.clone();
    let mut most: f64 = 0.0;
    for (b, some) in points.chunks(4).enumerate() {
        let dabs: Vec<Dab> = some.iter().map(|p| Dab::round(p.x, p.y, 25.0)).collect();
        let which = if start.contains(&b) {
            Some(0)
        } else if end.contains(&b) {
            Some(1)
        } else {
            None
        };
        let before = which.map(|_| tiles(&layer));
        let had = s.points.len();
        let t = Instant::now();
        s.add(&dabs, &mut layer);
        let took = ms(t);
        most = most.max(took);
        let Some(i) = which else { continue };
        let area = s.changed_tiles(had).unwrap_or(IRect::EMPTY).intersect(under.reach());
        now_ms[i].push(took);
        now_pts[i].push(s.live.outlines_within(area).iter().map(Vec::len).sum::<usize>() as f64);
        changed[i].push(before.unwrap_or_default().iter().zip(tiles(&layer)).filter(|(a, b)| **a != *b).count());
        // the old way: the whole line outlined, filled within the same tiles
        let t = Instant::now();
        let line = s.line(&s.points);
        line.draw_within(&mut scratch, area);
        old_ms[i].push(ms(t));
        old_pts[i].push(line.stroke_outlines().iter().map(Vec::len).sum::<usize>() as f64);
    }
    let tiles_most = |v: &[usize]| v.iter().max().copied().unwrap_or(0);
    let [(a, b), (oa, ob), (pa, pb), (qa, qb)] =
        [&now_ms, &old_ms, &now_pts, &old_pts].map(|v| (median(&v[0]), median(&v[1])));
    println!(
        "a batch (median): {a:.3} ms at the start, {b:.3} ms once {} points long (most {most:.2} ms); the old way {oa:.3} and {ob:.3} ms",
        points.len()
    );
    println!("outline points filled a batch: {pa} at the start, {pb} at the end; the old way {qa} and {qb}");
    println!(
        "tiles changed a batch: {} at the start, {} at the end ({TILE} px each)",
        tiles_most(&changed[0]),
        tiles_most(&changed[1])
    );
    // the same pixels as the whole line drawn again
    let full = drawn_whole(&s, &under);
    let (n, most_off) = differ(&layer, &full, under.bounds());
    println!("at its end: {n} pixels off the whole line drawn again, by {most_off} at most");
    assert!(most_off <= 1, "off by {most_off}");
    // each batch changes only the tiles round its own piece, however long the line is (its reach
    // twice the width and more each side of the piece: at most 5 × 5 tiles at 50 px; the whole
    // line redrawn changed 224 at its end)
    assert!(tiles_most(&changed[1]) <= 25, "{} tiles changed by a batch at the end", tiles_most(&changed[1]));
    // the work a batch does: only the runs of the outline near its tiles (more at the end, where
    // the row before runs through them too), not the whole line's (1029 points against 11950
    // measured); the old way fails it by definition
    assert!(pb * 5.0 < qb, "{pb} outline points a batch at the end against the whole line's {qb}");
    // and its time stays within a frame (here both ways spend it filling the tiles: the rows are
    // level, so the line's far parts cross no pixel row there; see the speed tests for a line that
    // wavers, where the old way took 16 ms a batch)
    assert!(b < (3.0 * a).max(a + 2.0), "{b:.3} ms a batch at the end against {a:.3} ms at the start");
    assert!(b < 8.0, "{b:.3} ms a batch");
}
