//! The trace looks only at the tiles holding pixels: it finds the outlines the scan of the whole
//! box round them found, point for point, and its work follows what is painted, not that box (a
//! Vector Shape stroke may now lie far past the canvas on either side of it).

use std::time::Instant;

use super::*;
use crate::vector::outline::disc;
use crate::vector::render::{Lay, lay};

/// The outlines as the whole box round the picture's pixels scanned them (the yardstick).
fn trace_whole(picture: &Raster, threshold: u8) -> Vec<Vec<Vec2>> {
    // (past the canvas too, as far as the picture holds pixels)
    let r = picture.content_bounds();
    if r.is_empty() {
        return Vec::new();
    }
    // the samples: pixel centres, with a clear pixel all round
    let (x0, y0) = (r.x0 - 1, r.y0 - 1);
    let (w, h) = (r.width() as usize + 2, r.height() as usize + 2);
    let mut v = vec![0.0f32; w * h];
    let pixels = picture.reader();
    for j in 1..h.saturating_sub(1) {
        for i in 1..w.saturating_sub(1) {
            let (x, y) = (x0 + i as i32, y0 + j as i32);
            if let Some(s) = v.get_mut(j * w + i) {
                *s = f32::from(pixels.at(i64::from(x), i64::from(y))[3]);
            }
        }
    }
    let th = f32::from(threshold);
    let at = |i: usize, j: usize| v.get(j * w + i).copied().unwrap_or(0.0);
    let inside = |i: usize, j: usize| at(i, j) >= th;
    // an edge between samples: across (from (i, j) to (i+1, j)) or down (to (i, j+1))
    type Edge = (bool, usize, usize);
    let point = |e: Edge| -> Vec2 {
        let (across, i, j) = e;
        let (a, b) = if across { (at(i, j), at(i + 1, j)) } else { (at(i, j), at(i, j + 1)) };
        let t = if (b - a).abs() > 1e-6 { ((th - a) / (b - a)).clamp(0.0, 1.0) } else { 0.5 };
        let (fx, fy) = if across { (i as f32 + t, j as f32) } else { (i as f32, j as f32 + t) };
        Vec2::new(x0 as f32 + fx + 0.5, y0 as f32 + fy + 0.5)
    };
    let mut next: std::collections::HashMap<Edge, Edge> = std::collections::HashMap::new();
    // the edges in the order found (top to bottom), each outline walked from the first of its
    // found, so the same picture always traces the same
    let mut found: Vec<Edge> = Vec::new();
    for j in 0..h - 1 {
        for i in 0..w - 1 {
            // corners clockwise from the top left, and the edges after each
            let c = [inside(i, j), inside(i + 1, j), inside(i + 1, j + 1), inside(i, j + 1)];
            let e: [Edge; 4] = [(true, i, j), (false, i + 1, j), (true, i, j + 1), (false, i, j)];
            let corner = |k: usize| c.get(k % 4).copied().unwrap_or(false);
            let edge = |k: usize| e.get(k % 4).copied().unwrap_or((true, 0, 0));
            // edges where the walk leaves the inside, and where it comes back in
            let leaving: Vec<usize> = (0..4).filter(|&k| corner(k) && !corner(k + 1)).collect();
            let entering: Vec<usize> = (0..4).filter(|&k| !corner(k) && corner(k + 1)).collect();
            match (leaving.as_slice(), entering.as_slice()) {
                ([a], [b]) => {
                    next.insert(edge(*a), edge(*b));
                    found.push(edge(*a));
                }
                ([a0, a1], [b0, b1]) => {
                    // a saddle: the middle decides whether the insides meet
                    let mid = (at(i, j) + at(i + 1, j) + at(i + 1, j + 1) + at(i, j + 1)) / 4.0 >= th;
                    // leaving edge k pairs with the entering edge after it (cutting off the
                    // outside corner between) when the insides meet, else the one before
                    let pair = |a: usize| {
                        let want = if mid { (a + 1) % 4 } else { (a + 3) % 4 };
                        if *b0 == want { *b0 } else { *b1 }
                    };
                    next.insert(edge(*a0), edge(pair(*a0)));
                    next.insert(edge(*a1), edge(pair(*a1)));
                    found.extend([edge(*a0), edge(*a1)]);
                }
                _ => {}
            }
        }
    }
    let mut out = Vec::new();
    for start in found {
        if !next.contains_key(&start) {
            continue;
        }
        let mut run = Vec::new();
        let mut e = start;
        while let Some(n) = next.remove(&e) {
            run.push(point(e));
            e = n;
            if e == start {
                break;
            }
        }
        if run.len() > SMALLEST_TRACE {
            out.push(run);
        }
    }
    out
}

/// A small random number source (xorshift), the same run after run.
fn numbers(seed: u64) -> impl FnMut() -> f32 {
    let mut s = seed.max(1);
    move || {
        s ^= s << 13;
        s ^= s >> 7;
        s ^= s << 17;
        (s >> 40) as f32 / (1u64 << 24) as f32
    }
}

/// `outlines` laid black on `r` (non-zero), within `area`.
fn laid(r: &mut Raster, outlines: &[Vec<Vec2>], area: IRect) {
    let cov = scan::coverage(outlines, FillRule::NonZero, area);
    lay(r, &cov, Rgba::BLACK, Lay::Over);
}

/// Whether two traces are the same outlines, in the same order, from the same points (within
/// a thousandth of a pixel: the points are worked out from the pixels' places in another order,
/// and 3000 pixels out a float's step is a quarter of that).
fn same(a: &[Vec<Vec2>], b: &[Vec<Vec2>]) -> bool {
    a.len() == b.len()
        && a.iter().zip(b).all(|(x, y)| x.len() == y.len() && x.iter().zip(y).all(|(p, q)| p.distance(*q) < 1e-3))
}

/// The area a run goes round, worked out from its first point (far out, a float's products of
/// places lose the area).
fn area_of(run: &[Vec2]) -> f32 {
    let o = run.first().copied().unwrap_or(Vec2::ZERO);
    let moved: Vec<Vec2> = run.iter().map(|p| Vec2::new(p.x - o.x, p.y - o.y)).collect();
    signed_area(&moved).abs()
}

#[test]
fn tracing_by_tiles_finds_the_outlines_the_whole_scan_found() {
    let mut pictures: Vec<(String, Raster)> = Vec::new();
    // discs and rings of many sizes, some across the canvas's edges and past them
    for (k, (x, y, r)) in
        [(50.3, 50.6, 20.0), (5.0, 60.0, 30.0), (190.0, 10.0, 45.0), (100.0, 100.0, 140.0), (64.0, 64.0, 0.8)]
            .into_iter()
            .enumerate()
    {
        let mut pic = Raster::new(200, 150);
        let area = IRect::new(-400, -400, 600, 600).intersect(pic.reach());
        let mut inner = disc(Vec2::new(x, y), r * 0.4);
        inner.reverse();
        laid(&mut pic, &[disc(Vec2::new(x, y), r), inner], area);
        pictures.push((format!("ring {k}"), pic));
    }
    // speckles: many saddles, outlines touching at corners, pixels just under and over the
    // threshold
    for seed in 1..6u64 {
        let mut next = numbers(seed);
        let mut pic = Raster::new(130, 70);
        let w = 150usize;
        let mut px = vec![0u8; w * 90 * 4];
        for p in px.chunks_mut(4) {
            let a = match (next() * 4.0) as u32 {
                0 => 255,
                1 => (100.0 + next() * 50.0) as u8,
                _ => 0,
            };
            p.copy_from_slice(&[0, 0, 0, a]);
        }
        pic.paste_any(-10, -10, w as u32, 90, &px);
        pictures.push((format!("speckles {seed}"), pic));
    }
    // a stroke's band far past the canvas on the left and on the right, in a picture let reach
    // there
    let mut pic = Raster::new(300, 200).reaching(IRect::new(-3000, -500, 3300, 700));
    pic.paste_any(-2900, 90, 6100, 30, &[0, 0, 0, 255].repeat(6100 * 30));
    pic.paste_any(3100, -400, 40, 1000, &[0, 0, 0, 200].repeat(40 * 1000));
    pictures.push(("far bands".into(), pic));
    let mut bad = Vec::new();
    for (what, pic) in &pictures {
        let (tiles, whole) = (trace(pic, TRACE_THRESHOLD), trace_whole(pic, TRACE_THRESHOLD));
        if !same(&tiles, &whole) {
            bad.push(format!(
                "{what}: {} outlines of {} points by tiles, {} of {} by the whole scan",
                tiles.len(),
                tiles.iter().map(Vec::len).sum::<usize>(),
                whole.len(),
                whole.iter().map(Vec::len).sum::<usize>()
            ));
        }
    }
    assert!(bad.is_empty(), "{bad:#?}");
}

/// Two blots far apart (a picture let reach 32 768 pixels each way from its canvas): the trace
/// finds both as it finds the same blot on the canvas, looking at their tiles only. The whole
/// box's scan took 4 bytes for each of its 4.3 billion pixels.
#[test]
fn tracing_two_blots_far_apart_looks_at_their_tiles_only() {
    let far = 32_768;
    let blot = [0, 0, 0, 255].repeat(12 * 12);
    let mut pic = Raster::new(100, 100).reaching(IRect::new(-far, -far, far, far));
    pic.paste_any(-30_000, -30_000, 12, 12, &blot);
    pic.paste_any(30_000, 30_000, 12, 12, &blot);
    let mut near = Raster::new(100, 100);
    near.paste_any(40, 40, 12, 12, &blot);
    let started = Instant::now();
    let runs = trace(&pic, TRACE_THRESHOLD);
    let took = started.elapsed();
    let one = trace(&near, TRACE_THRESHOLD).first().map_or(0.0, |r| area_of(r));
    let areas: Vec<f32> = runs.iter().map(|r| area_of(r)).collect();
    eprintln!("two blots 85 000 px apart traced in {took:?}: {areas:?} px², the same blot on the canvas {one} px²");
    assert_eq!(runs.len(), 2);
    assert!(one > 140.0 && areas.iter().all(|a| (a - one).abs() < 0.05), "{areas:?} against {one}");
    assert!(took.as_secs_f32() < 0.5, "{took:?}");
}
