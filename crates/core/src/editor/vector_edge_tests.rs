//! A Vector Shape stroke drawn on past the canvas's edge keeps its outline there, as the same
//! brush's Vector Stroke line does. A tester's shapes stopped at the page's edge while the lines
//! of the same brush ran on past it (discord): the stamps a shape is traced from were laid only
//! within the layer's stroke area, the canvas and a quarter of it past each edge cut to the
//! layer's reach (nothing past a canvas of 4096² pixels or more).

use std::time::Instant;

use tooncraft_engine::brush::BrushMode;
use tooncraft_engine::colour::Rgba;
use tooncraft_engine::geom::{Affine, IRect, Vec2};
use tooncraft_engine::project::Project;
use tooncraft_engine::raster::quarter_round;
use tooncraft_engine::vector::VectorShape;
use tooncraft_engine::vector::path::signed_area;
use tooncraft_engine::view::View;

use crate::editor::{Editor, Tool, Viewport};
use crate::touch::{Phase, PointerEvent, PointerKind, Touches};

/// How far the canvas sits from the screen's top left, with as much room past its other edges.
const MARGIN: f32 = 4000.0;

/// The brush's size in pixels.
const PX: f32 = 20.0;

/// A `w` × `h` canvas holding a vector layer, shown 1:1 with room all round it, and the brush the
/// brush tool starts with (the stock round brush) in `mode`.
fn editor(w: u32, h: u32, mode: BrushMode) -> Editor {
    let mut p = Project::new("t", w, h, 24);
    let v = p.new_vector_layer("Vector");
    p.scenes[0].layers[0].drawings[0].layers = vec![v];
    let mut e = Editor::new(p);
    let (sw, sh) = (w as f32 + 2.0 * MARGIN, h as f32 + 2.0 * MARGIN);
    e.set_viewport(Viewport { width: sw, height: sh, density: 1.0, insets: [0.0; 4] });
    e.view = View::from_affine(Affine::translate(Vec2::new(MARGIN, MARGIN)));
    e.tap_tool(Tool::Brush);
    let id = e.tool_brush().brush.clone();
    if let Some(b) = e.library.find(&id).and_then(|(c, b)| e.library.get_mut(c, b)) {
        b.mode = mode;
        // (no grain: it lies fixed to the canvas, so the same stroke elsewhere covers a little more
        // or less)
        b.grain = String::new();
    }
    let size = e.brush().slider_for_px(PX);
    e.set_brush_size(size);
    e.set_colour(Rgba::BLACK);
    e
}

/// The pen's samples of a stroke through `points` (canvas pixels): a sample every `step` pixels
/// along it, 8 ms apart, at half pressure, lifted at its end.
fn pen(e: &mut Editor, points: &[Vec2], step: f32) {
    let mut at = Vec::new();
    for w in points.windows(2) {
        let (a, b) = (w[0], w[1]);
        let n = (a.distance(b) / step).ceil().max(1.0) as usize;
        at.extend((0..n).map(|k| a.lerp(b, k as f32 / n as f32)));
    }
    at.extend(points.last());
    let mut t = Touches::default();
    let last = at.len();
    for (k, p) in at.iter().chain(at.last()).enumerate() {
        let phase = match k {
            0 => Phase::Down,
            _ if k == last => Phase::Up,
            _ => Phase::Move,
        };
        let ev = PointerEvent {
            id: 1,
            phase,
            kind: PointerKind::Pen,
            x: p.x + MARGIN,
            y: p.y + MARGIN,
            pressure: 0.5,
            radius: 0.0,
            tilt: 0.0,
            orientation: 0.0,
            time: k as f64 * 0.008,
        };
        t.handle(e, ev);
    }
}

/// The layer's top shape.
fn top_shape(e: &Editor) -> Option<VectorShape> {
    e.current_drawing()?.layers.first()?.vector.as_ref()?.shapes.last().cloned()
}

/// What a straight stroke from `from` to `to` makes on a fresh `w` × `h` canvas with the brush in
/// `mode`.
fn drawn(w: u32, h: u32, mode: BrushMode, from: Vec2, to: Vec2) -> Option<VectorShape> {
    let mut e = editor(w, h, mode);
    pen(&mut e, &[from, to], 4.0);
    top_shape(&e)
}

/// The area a shape's fill covers (each outline's worked out from its first point: thousands of
/// pixels out, a float's products of places lose the area).
fn area(shape: &VectorShape) -> f32 {
    let about = |o: &Vec<Vec2>| {
        let first = o.first().copied().unwrap_or(Vec2::ZERO);
        signed_area(&o.iter().map(|p| Vec2::new(p.x - first.x, p.y - first.y)).collect::<Vec<_>>())
    };
    shape.fill_outlines().iter().map(about).sum::<f32>().abs()
}

/// How far a box reaches toward `way` (one of the four sides: +x, −x, +y, −y).
fn reach_toward(b: IRect, way: Vec2) -> f32 {
    if way.x > 0.0 {
        b.x1 as f32
    } else if way.x < 0.0 {
        -(b.x0 as f32)
    } else if way.y > 0.0 {
        b.y1 as f32
    } else {
        -(b.y0 as f32)
    }
}

/// A stroke from the middle of each edge of the canvas, `inside` pixels in, straight out to
/// `past` pixels past it: (the way out, its start, its end).
fn across_edges(w: u32, h: u32, inside: f32, past: f32) -> Vec<(Vec2, Vec2, Vec2)> {
    let (w, h) = (w as f32, h as f32);
    let (cx, cy) = (w / 2.0 + 0.3, h / 2.0 + 0.6);
    vec![
        (Vec2::new(1.0, 0.0), Vec2::new(w - inside, cy), Vec2::new(w + past, cy)),
        (Vec2::new(-1.0, 0.0), Vec2::new(inside, cy), Vec2::new(-past, cy)),
        (Vec2::new(0.0, 1.0), Vec2::new(cx, h - inside), Vec2::new(cx, h + past)),
        (Vec2::new(0.0, -1.0), Vec2::new(cx, inside), Vec2::new(cx, -past)),
    ]
}

/// A Vector Shape stroke drawn from inside the canvas out past each of its edges keeps its outline
/// out to the stroke's end, as the Vector Stroke line of the same brush does: on a small canvas
/// past the quarter page round it (where it was cut), on one of 4096² (cut at the edge).
#[test]
fn a_vector_shape_stroke_keeps_its_outline_past_each_edge_of_the_canvas() {
    let mut bad = Vec::new();
    for (w, h, past) in [(400u32, 300u32, 300.0f32), (4096, 4096, 300.0)] {
        for (way, from, to) in across_edges(w, h, 150.0, past) {
            let end = to.dot(way);
            let shape = drawn(w, h, BrushMode::VectorShape, from, to);
            let line = drawn(w, h, BrushMode::VectorStroke, from, to);
            let (Some(shape), Some(line)) = (shape, line) else {
                bad.push(format!("{w} x {h}, toward {way:?}: no shape or no line"));
                continue;
            };
            let (s, l) = (reach_toward(shape.bounds(), way), reach_toward(line.bounds(), way));
            println!("{w} x {h}, toward {way:?}: the stroke ends {end}, its shape reaches {s}, its line {l}");
            // (the end's stamp reaches half the brush past it)
            if s < end || s > end + PX || l < end {
                bad.push(format!("{w} x {h}, toward {way:?}: ends at {end}, the shape reaches {s}, the line {l}"));
            }
        }
    }
    assert!(bad.is_empty(), "{bad:#?}");
}

/// A Vector Shape stroke across each edge covers as much as the same stroke drawn wholly inside
/// the canvas, moved by whole pixels (within 2 %; cut at the edge as it was, it lost 8 % or more).
#[test]
fn a_vector_shape_stroke_across_an_edge_covers_as_much_as_the_same_stroke_inside() {
    let mut bad = Vec::new();
    for (w, h, past) in [(400u32, 300u32, 120.0f32), (4096, 4096, 150.0)] {
        for (way, from, to) in across_edges(w, h, 120.0, past) {
            // the same stroke moved wholly inside: its middle at the canvas's middle
            let mid = from.lerp(to, 0.5);
            let shift = Vec2::new((w as f32 / 2.0 - mid.x).round(), (h as f32 / 2.0 - mid.y).round());
            let moved = |p: Vec2| Vec2::new(p.x + shift.x, p.y + shift.y);
            let across = drawn(w, h, BrushMode::VectorShape, from, to).map_or(0.0, |s| area(&s));
            let inside = drawn(w, h, BrushMode::VectorShape, moved(from), moved(to)).map_or(0.0, |s| area(&s));
            println!("{w} x {h}, toward {way:?}: across the edge {across:.0} px², inside {inside:.0} px²");
            if inside <= 0.0 || (across - inside).abs() > inside * 0.02 {
                bad.push(format!("{w} x {h}, toward {way:?}: {across:.0} px² across the edge, {inside:.0} inside"));
            }
        }
    }
    assert!(bad.is_empty(), "{bad:#?}");
}

/// A long Vector Shape stroke running far off past the page (60 000 pixels out and back, then
/// round the canvas wide of it) stays bounded: its stamps are laid only within the layer's reach
/// and a quarter page round it, the memory they hold (picture and coverage) no more than a band
/// of the brush's width across that area, and its end (the trace and the fit) quick. The shape
/// keeps what lies within that area.
#[test]
fn a_long_vector_shape_stroke_far_past_the_page_stays_bounded() {
    let (w, h) = (400u32, 300u32);
    let mut e = editor(w, h, BrushMode::VectorShape);
    let area = e.current_drawing().and_then(|d| d.layers.first()).map(|l| l.pixels.reach()).unwrap_or(IRect::EMPTY);
    let area = area.union(quarter_round(w, h));
    let far = 60_000.0;
    let points = [
        Vec2::new(200.0, 150.0),
        Vec2::new(200.0 + far, 150.0),
        Vec2::new(200.0 + far, 170.0),
        Vec2::new(200.0, 170.0),
        Vec2::new(-1000.0, -1000.0),
        Vec2::new(1400.0, -1000.0),
        Vec2::new(1400.0, 1300.0),
        Vec2::new(-1000.0, 1300.0),
        Vec2::new(-1000.0, -900.0),
    ];
    // every sample but the lift, then the memory the stroke holds, then the lift
    let mut at = Vec::new();
    for p in points.windows(2) {
        let n = (p[0].distance(p[1]) / 16.0).ceil() as usize;
        at.extend((0..n).map(|k| p[0].lerp(p[1], k as f32 / n as f32)));
    }
    let started = Instant::now();
    let mut t = Touches::default();
    for (k, p) in at.iter().enumerate() {
        let ev = PointerEvent {
            id: 1,
            phase: if k == 0 { Phase::Down } else { Phase::Move },
            kind: PointerKind::Pen,
            x: p.x + MARGIN,
            y: p.y + MARGIN,
            pressure: 0.5,
            radius: 0.0,
            tilt: 0.0,
            orientation: 0.0,
            time: k as f64 * 0.008,
        };
        t.handle(&mut e, ev);
    }
    let drawn_in = started.elapsed();
    let held = e.stroke.as_ref().and_then(|s| s.vector.as_ref()).map_or(0, |v| {
        v.stamp.painted_bytes() + v.stamper.as_ref().map_or(0, tooncraft_engine::paint::StrokePaint::held_bytes)
    });
    let last = at.last().copied().unwrap_or(Vec2::ZERO);
    let lifted = Instant::now();
    t.handle(
        &mut e,
        PointerEvent {
            id: 1,
            phase: Phase::Up,
            kind: PointerKind::Pen,
            x: last.x + MARGIN,
            y: last.y + MARGIN,
            pressure: 0.5,
            radius: 0.0,
            tilt: 0.0,
            orientation: 0.0,
            time: at.len() as f64 * 0.008,
        },
    );
    let ended_in = lifted.elapsed();
    let shape = top_shape(&e);
    let bounds = shape.as_ref().map_or(IRect::EMPTY, VectorShape::bounds);
    // a band of the brush's width (and a tile each side) along the area's every side and across it
    // and back: the stroke's tiles within it
    let tile = 64u64;
    let band = (PX as u64).div_ceil(tile) + 2;
    let along = 2 * (u64::from(area.width()) + u64::from(area.height())) / tile + 2 * u64::from(area.width()) / tile;
    let most = band * along * tile * tile * (4 + 4) + (4 << 20);
    println!(
        "{} samples drawn in {drawn_in:?}, ended in {ended_in:?}; {:.1} MB held (at most {:.1}); the shape {bounds:?} within {area:?}",
        at.len(),
        held as f64 / 1e6,
        most as f64 / 1e6
    );
    assert!(shape.is_some(), "the stroke left nothing");
    // (the outline lies between pixel centres, its curves within a few pixels of them)
    let slack = IRect::new(area.x0 - 4, area.y0 - 4, area.x1 + 4, area.y1 + 4);
    assert!(bounds.intersect(slack) == bounds, "{bounds:?} past {area:?}");
    // it went round the canvas wide of it: the shape reaches out there
    assert!(bounds.x0 <= -1000 && bounds.y0 <= -1000 && bounds.x1 >= 1400 && bounds.y1 >= 1300, "{bounds:?}");
    assert!(held > 0 && held <= most, "{held} bytes held, at most {most}");
    assert!(ended_in.as_secs_f32() < 5.0, "the stroke's end took {ended_in:?}");
}
