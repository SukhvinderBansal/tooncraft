//! Erasing vector lines leaves no dots: a tester's video (#84) showed small dots left where lines
//! were scribbled out, which the eraser then never took. A line with no length (a tap of the pen,
//! or a hair of a line a cut left at its end) gave the eraser's clip no piece to cut.

use tooncraft_engine::brush::BrushMode;
use tooncraft_engine::colour::Rgba;
use tooncraft_engine::geom::{Affine, Vec2};
use tooncraft_engine::project::Project;
use tooncraft_engine::vector::VectorArt;
use tooncraft_engine::vector::path::{FLATNESS, Subpath};

use crate::editor::{Editor, Tool, Viewport};

/// A `w` × `h` canvas with a vector layer, shown 1:1, the brush a round vector line `px` wide.
fn editor(w: u32, h: u32, px: f32) -> Editor {
    let mut p = Project::new("t", w, h, 24);
    let v = p.new_vector_layer("Vector");
    p.scenes[0].layers[0].drawings[0].layers = vec![v];
    let mut e = Editor::new(p);
    e.set_viewport(Viewport { width: w as f32, height: h as f32, density: 1.0, insets: [0.0; 4] });
    e.view = tooncraft_engine::view::View::from_affine(Affine::IDENTITY);
    e.tap_tool(Tool::Brush);
    let id = e.tool_brush().brush.clone();
    if let Some(b) = e.library.find(&id).and_then(|(c, b)| e.library.get_mut(c, b)) {
        b.mode = BrushMode::VectorStroke;
        b.vector_smoothing = 0.34;
    }
    e.set_brush_size_px(px);
    e.set_colour(Rgba::from_rgb_hex(0xff4020));
    e
}

/// A pen stroke through `pts`, samples 1/120 s apart.
fn stroke(e: &mut Editor, pts: &[Vec2]) {
    let Some(&first) = pts.first() else { return };
    e.set_pen_time(0.0);
    assert!(e.stroke_begin(first, 1.0));
    for (k, p) in pts.iter().enumerate().skip(1) {
        e.set_pen_time(k as f64 / 120.0);
        e.stroke_to(*p, 1.0);
    }
    e.stroke_end();
}

fn art(e: &Editor) -> VectorArt {
    e.current_drawing().and_then(|d| d.layers.iter().find_map(|l| l.vector.clone())).unwrap_or_default()
}

fn pieces(e: &Editor) -> Vec<Subpath> {
    art(e).shapes.iter().flat_map(|s| s.subpaths.clone()).collect()
}

fn length(s: &Subpath) -> f32 {
    s.flatten(FLATNESS).windows(2).map(|w| w[0].distance(w[1])).sum()
}

/// Seeded numbers in 0..1.
fn numbers(mut seed: u64) -> impl FnMut() -> f32 {
    move || {
        seed = seed.wrapping_mul(6_364_136_223_846_793_005).wrapping_add(1_442_695_040_888_963_407);
        ((seed >> 40) as f32) / (1u64 << 24) as f32
    }
}

/// A sketch of lines with the pen tapped down here and there (as it touches down between
/// strokes), scribbled out with quick eraser strokes over and over, as in the video: every line
/// and every dot goes, and no stroke leaves a piece without length.
#[test]
fn scribbling_out_a_sketch_of_lines_and_taps_leaves_no_dots() {
    let mut rnd = numbers(0x2545_f491_4f6c_dd1d);
    let mut e = editor(1920, 1080, 8.0);
    for _ in 0..12 {
        let mut dir = rnd() * std::f32::consts::TAU;
        let bend = rnd() * 0.08 - 0.04;
        let step = 2.0 + rnd() * 3.0;
        let mut p = Vec2::new(820.0 + rnd() * 280.0, 380.0 + rnd() * 280.0);
        let mut pts = vec![p];
        for _ in 0..10 + (rnd() * 20.0) as usize {
            dir += bend;
            p = p + Vec2::new(dir.cos(), dir.sin()) * step;
            pts.push(p);
        }
        stroke(&mut e, &pts);
    }
    // taps: the pen down and up at one place, and down with a stray sample at that place
    let taps = [Vec2::new(900.3, 450.7), Vec2::new(1010.6, 600.2), Vec2::new(1080.45, 420.15)];
    for (k, at) in taps.iter().enumerate() {
        stroke(&mut e, &vec![*at; 1 + k]);
    }
    let made = pieces(&e).len();
    assert!(made >= 12 + taps.len(), "{made} pieces drawn");
    // (each tap shows as a dot the line's width)
    let shown =
        |e: &Editor, at: Vec2| e.current_drawing().map_or(0, |d| d.layers[0].pixels.pixel(at.x as u32, at.y as u32)[3]);
    for at in taps {
        assert!(shown(&e, at) > 200, "the tap at {at:?} shows no dot");
    }
    e.tap_tool(Tool::Eraser);
    e.set_brush_size_px(60.0);
    let mut dots = Vec::new();
    // back and forth over the sketch, a row at a time, at a quick hand's speed (samples up to
    // 40 px apart), three times over
    for pass in 0..3 {
        let mut y = 200.0 + pass as f32 * 7.0;
        while y < 880.0 {
            let mut pts = Vec::new();
            let mut x = 600.0;
            while x < 1320.0 {
                pts.push(Vec2::new(x, y + rnd() * 6.0));
                x += 8.0 + rnd() * 32.0;
            }
            let before = pieces(&e);
            stroke(&mut e, &pts);
            // (a dot the stroke made: one that wasn't there before it)
            let made: Vec<Subpath> =
                pieces(&e).into_iter().filter(|s| length(s) <= 0.01 && !before.contains(s)).collect();
            dots.extend(made.into_iter().map(|s| (pass, y, s.points)));
            y += 35.0;
        }
    }
    let left = pieces(&e);
    eprintln!("{made} pieces drawn; {} left after scribbling them out, {} dots made", left.len(), dots.len());
    assert!(dots.is_empty(), "dots made by strokes: {dots:?}");
    assert!(left.is_empty(), "left after scribbling over it all: {left:?}");
    for at in taps {
        assert_eq!(shown(&e, at), 0, "the dot at {at:?} still shows");
    }
}

/// Random scribbles over random sketches at several line and eraser sizes: each piece of line
/// under a pixel long that they leave (a line's end just past a stroke's edge) goes with one more
/// stroke over it, and none is without length.
#[test]
fn every_short_piece_erasing_leaves_goes_with_a_stroke_over_it() {
    let mut rnd = numbers(0x9e37_79b9_7f4a_7c15);
    let (mut runs, mut short, mut stayed, mut dots) = (0usize, 0usize, Vec::new(), 0usize);
    for round in 0..6 {
        let mut e = editor(1920, 1080, 6.0 + 2.0 * round as f32);
        for _ in 0..20 {
            let mut dir = rnd() * std::f32::consts::TAU;
            let bend = rnd() * 0.08 - 0.04;
            let step = 2.0 + rnd() * 6.0;
            let mut p = Vec2::new(700.0 + rnd() * 500.0, 300.0 + rnd() * 500.0);
            let mut pts = vec![p];
            for _ in 0..10 + (rnd() * 50.0) as usize {
                dir += bend;
                p = p + Vec2::new(dir.cos(), dir.sin()) * step;
                pts.push(p);
            }
            stroke(&mut e, &pts);
        }
        e.tap_tool(Tool::Eraser);
        e.set_brush_size_px(20.0 + rnd() * 60.0);
        for _ in 0..25 {
            let mut dir = rnd() * std::f32::consts::TAU;
            let step = 3.0 + rnd() * 40.0;
            let mut p = Vec2::new(650.0 + rnd() * 600.0, 250.0 + rnd() * 600.0);
            let mut pts = vec![p];
            for _ in 0..3 + (rnd() * 30.0) as usize {
                dir += rnd() * 1.2 - 0.6;
                p = p + Vec2::new(dir.cos(), dir.sin()) * step;
                pts.push(p);
            }
            stroke(&mut e, &pts);
        }
        let left = pieces(&e);
        runs += left.len();
        dots += left.iter().filter(|s| length(s) <= 0.01).count();
        for s in left.iter().filter(|s| length(s) < 1.0) {
            short += 1;
            let at = s.points[0].at;
            stroke(&mut e, &[at + Vec2::new(-30.0, -5.0), at, at + Vec2::new(30.0, 5.0)]);
            if pieces(&e).contains(s) {
                stayed.push((round, length(s), s.points.clone()));
            }
        }
    }
    eprintln!("{runs} pieces left, {short} under a pixel, {dots} without length, {} stayed", stayed.len());
    assert_eq!(dots, 0, "pieces without length left");
    assert!(stayed.is_empty(), "short pieces a stroke over them didn't take: {stayed:?}");
}
