//! A stroke's end on a vector layer draws its picture again only where the stroke changed it:
//! the whole layer drawn again from all its shapes took longer the more lines it held (#82: vector
//! brushes and the eraser slow on a tablet; 1920 × 1080 on the PC, a 1600 px line's end took
//! 23 ms with 1 line on the layer, 556 ms with 121; the eraser's 32 and 566 ms).
use std::time::Instant;

use tooncraft_engine::brush::BrushMode;
use tooncraft_engine::colour::Rgba;
use tooncraft_engine::geom::{Affine, IRect, Vec2};
use tooncraft_engine::project::Project;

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
    }
    e.set_brush_size_px(px);
    e.set_colour(Rgba::from_rgb_hex(0x101010));
    e
}

/// A wavy line from (`x`, `y`) rightwards, `n` samples `step` px apart.
fn wave(x: f32, y: f32, n: usize, step: f32) -> Vec<Vec2> {
    (0..n).map(|i| Vec2::new(x + i as f32 * step, y + 12.0 * (i as f32 * step * 0.025).sin())).collect()
}

/// A pen stroke through `pts` at 240 samples a second: how long its start, a sample (the median),
/// its slowest sample and its end took (ms).
fn timed(e: &mut Editor, pts: &[Vec2]) -> (f64, f64, f64, f64) {
    let ms = |t: Instant| t.elapsed().as_secs_f64() * 1000.0;
    e.set_pen_time(0.0);
    let t = Instant::now();
    assert!(e.stroke_begin(pts[0], 1.0));
    let begin = ms(t);
    let mut each = Vec::new();
    for (k, p) in pts.iter().enumerate().skip(1) {
        e.set_pen_time(k as f64 / 240.0);
        let t = Instant::now();
        e.stroke_to(*p, 1.0);
        each.push(ms(t));
    }
    let t = Instant::now();
    e.stroke_end();
    let end = ms(t);
    each.sort_by(f64::total_cmp);
    (begin, each[each.len() / 2], *each.last().unwrap(), end)
}

/// The layer's picture, and the same layer's shapes drawn again whole.
fn pictures(e: &Editor) -> (tooncraft_engine::raster::Raster, tooncraft_engine::raster::Raster) {
    let l = e.current_drawing().and_then(|d| d.layers.iter().find(|l| l.vector.is_some())).expect("a vector layer");
    let mut whole = l.clone();
    whole.redraw();
    (l.pixels.clone(), whole.pixels)
}

/// The pixels of `a` and `b` that differ, and by how much at most (over the layers' reach).
fn differ(a: &tooncraft_engine::raster::Raster, b: &tooncraft_engine::raster::Raster) -> (usize, u8) {
    let rect: IRect = a.reach().union(b.reach());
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

/// 1. Lines drawn, erased across and drawn behind and past the page's edge: after every stroke
///    the layer's picture is its shapes drawn again whole.
#[test]
fn a_strokes_end_leaves_the_picture_its_shapes_drawn_again_whole() {
    let (w, h) = (640u32, 400u32);
    let mut e = editor(w, h, 14.0);
    let check = |e: &mut Editor, what: &str| {
        let (shown, whole) = pictures(e);
        let (n, most) = differ(&shown, &whole);
        println!("{what}: {n} pixels off the shapes drawn again whole, by {most} at most");
        assert!(most <= 1 && n <= 4, "{what}: {n} pixels off, by {most}");
    };
    for k in 0..6 {
        let y = 40.0 + k as f32 * 55.0;
        let pts: Vec<Vec2> =
            (0..180).map(|i| Vec2::new(-30.0 + i as f32 * 4.0, y + 30.0 * (i as f32 * 0.08).sin())).collect();
        let _ = timed(&mut e, &pts);
        check(&mut e, &format!("line {k}"));
    }
    e.tap_tool(Tool::Eraser);
    for k in 0..3 {
        let pts: Vec<Vec2> =
            (0..120).map(|i| Vec2::new(100.0 + k as f32 * 150.0 + i as f32 * 0.8, 10.0 + i as f32 * 3.2)).collect();
        let _ = timed(&mut e, &pts);
        check(&mut e, &format!("cut {k}"));
    }
    // a tap of the eraser on nothing, and one on a line
    let _ = timed(&mut e, &[Vec2::new(620.0, 390.0), Vec2::new(620.5, 390.0)]);
    check(&mut e, "a tap on nothing");
    let _ = timed(&mut e, &[Vec2::new(300.0, 40.0), Vec2::new(301.0, 41.0)]);
    check(&mut e, "a tap on a line");
}

/// 2. A line's and a cut's end with 120 lines on the layer cost about what they do with a few:
///    the end no longer draws every line again.
#[test]
fn a_strokes_end_costs_about_the_same_however_many_lines_the_layer_holds() {
    let (w, h) = (1920u32, 1080u32);
    let mut e = editor(w, h, 20.0);
    let mut drawn = 0;
    let mut ends = Vec::new();
    for target in [3usize, 120] {
        // a drawing's lines: 300 px each, five to a row, 24 rows down the page
        while drawn < target {
            let (col, row) = (drawn % 5, drawn / 5 % 24);
            let _ = timed(&mut e, &wave(100.0 + col as f32 * 350.0, 60.0 + row as f32 * 38.0, 50, 6.0));
            drawn += 1;
        }
        // the median of 3, so one end the machine held up doesn't decide it
        let mut line = Vec::new();
        let mut cut = Vec::new();
        for k in 0..3 {
            let (.., end) = timed(&mut e, &wave(300.0 + k as f32 * 400.0, 75.0 + k as f32 * 300.0, 100, 6.0));
            line.push(end);
            e.tap_tool(Tool::Eraser);
            let er: Vec<Vec2> = (0..60)
                .map(|i| Vec2::new(250.0 + k as f32 * 500.0 + i as f32, 100.0 + k as f32 * 250.0 + i as f32 * 2.0))
                .collect();
            let (.., end) = timed(&mut e, &er);
            cut.push(end);
            e.tap_tool(Tool::Brush);
        }
        line.sort_by(f64::total_cmp);
        cut.sort_by(f64::total_cmp);
        println!("{} lines on the layer: a line's end {:.2} ms, a cut's end {:.2} ms", drawn + 3, line[1], cut[1]);
        ends.push((line[1], cut[1]));
    }
    let ((line_few, cut_few), (line_many, cut_many)) = (ends[0], ends[1]);
    // what the end did before: the layer's shapes all drawn again (the old code failed the bounds
    // below by this alone)
    let l = e.current_drawing().and_then(|d| d.layers.iter().find(|l| l.vector.is_some())).cloned();
    let mut l = l.expect("a vector layer");
    let t = Instant::now();
    l.redraw();
    let whole = t.elapsed().as_secs_f64() * 1000.0;
    println!("the layer drawn again whole: {whole:.2} ms");
    assert!(whole > (4.0 * line_few).max(line_few + 25.0), "drawing it all again took only {whole:.2} ms");
    assert!(
        line_many < (4.0 * line_few).max(line_few + 25.0),
        "a line's end {line_many:.2} ms against {line_few:.2} ms"
    );
    assert!(cut_many < (4.0 * cut_few).max(cut_few + 25.0), "a cut's end {cut_many:.2} ms against {cut_few:.2} ms");
    assert!(line_many < 120.0 && cut_many < 120.0, "{line_many:.2} ms, {cut_many:.2} ms");
}

/// 3. A line's pen samples cost about what they did at its start once it is 6000 samples long,
///    well within a frame: each outlines and fills only the runs of the line's outline near its
///    piece (#82: outlining the whole line again at each sample took 5 ms a sample on the PC, most
///    16, and a tablet lagged behind the pen).
#[test]
fn a_vector_lines_pen_samples_cost_the_same_however_long_it_gets() {
    use tooncraft_engine::brush::{LineCap, LineJoin};
    use tooncraft_engine::vector::VectorShape;
    let (w, h) = (1920u32, 1080u32);
    let run = w as f32 - 200.0;
    // back and forth across the page, wavering, 1.5 px between samples
    let pts: Vec<Vec2> = (0..6000)
        .map(|i| {
            let s = i as f32 * 1.5;
            let row = (s / run).floor();
            let along = s - row * run;
            let x = if row as i32 % 2 == 0 { 100.0 + along } else { w as f32 - 100.0 - along };
            Vec2::new(x, 80.0 + (row % 12.0) * (h as f32 - 160.0) / 12.0 + 10.0 * (s * 0.02).sin())
        })
        .collect();
    let width = 50.0;
    let mut e = editor(w, h, width);
    let id = e.tool_brush().brush.clone();
    if let Some(b) = e.library.find(&id).and_then(|(c, b)| e.library.get_mut(c, b)) {
        (b.line_cap, b.line_join) = (LineCap::Round, LineJoin::Round);
    }
    let ms = |t: Instant| t.elapsed().as_secs_f64() * 1000.0;
    e.set_pen_time(0.0);
    assert!(e.stroke_begin(pts[0], 1.0));
    let mut each = Vec::new();
    for (k, p) in pts.iter().enumerate().skip(1) {
        e.set_pen_time(k as f64 / 240.0);
        let t = Instant::now();
        e.stroke_to(*p, 1.0);
        each.push(ms(t));
    }
    let median = |v: &[f64]| {
        let mut v = v.to_vec();
        v.sort_by(f64::total_cmp);
        v[v.len() / 2]
    };
    let n = each.len();
    let (first, last) = (median(&each[10..310]), median(&each[n - 300..]));
    let most = each.iter().copied().fold(0.0, f64::max);
    // what the old way did besides at the end: the whole line outlined and filled within the
    // tiles round its last piece (the median of 5)
    let line = VectorShape::stroked(&pts, Rgba::from_rgb_hex(0x101010), width, LineCap::Round, LineJoin::Round);
    let at = pts[pts.len() - 1];
    let tiles = IRect::new(
        at.x as i32 / 64 * 64 - 64,
        at.y as i32 / 64 * 64 - 64,
        at.x as i32 / 64 * 64 + 128,
        at.y as i32 / 64 * 64 + 128,
    );
    let mut scratch = tooncraft_engine::raster::Raster::new(w, h);
    let old: Vec<f64> = (0..5)
        .map(|_| {
            let t = Instant::now();
            line.draw_within(&mut scratch, tiles);
            ms(t)
        })
        .collect();
    let old = last + median(&old);
    let t = Instant::now();
    e.stroke_end();
    let end = ms(t);
    println!(
        "a pen sample (median): {first:.3} ms at the start, {last:.3} ms {n} samples on (most {most:.2} ms), the old way about {old:.3} ms; the end {end:.2} ms"
    );
    // the eraser across the lines, for its numbers (its samples stamp only their own dabs)
    e.tap_tool(Tool::Eraser);
    let cut: Vec<Vec2> = (0..600).map(|i| Vec2::new(300.0 + i as f32 * 2.0, 60.0 + i as f32 * 1.6)).collect();
    let (_, cut_sample, cut_most, cut_end) = timed(&mut e, &cut);
    println!("the eraser across them: a sample {cut_sample:.3} ms (most {cut_most:.2} ms), the end {cut_end:.2} ms");
    let bound = (2.0 * first).max(first + 0.5);
    assert!(last < bound, "{last:.3} ms a sample at the end against {first:.3} ms at the start");
    assert!(old > bound, "the old way would take only {old:.3} ms a sample at the end");
    assert!(last < 1.5, "{last:.3} ms a sample");
}
