//! A pen's tap with a Vector Shape brush leaves the dot its stamps lay, as the same brush laying
//! pixels does. A tester's taps with a brush changed to draw vector shapes left nothing, the dot
//! shown while the pen was down gone as it lifted, but for a few that had slid into dashes
//! (discord): a small dot's outline was fitted as one curve from a point round to itself, which
//! no shape keeps, and the stroke went with it.

use tooncraft_engine::brush::{BrushMode, BrushSettings};
use tooncraft_engine::colour::Rgba;
use tooncraft_engine::geom::Affine;
use tooncraft_engine::project::Project;

use crate::editor::{Editor, Tool, Viewport};
use crate::touch::{Phase, PointerEvent, PointerKind, Touches};

/// A 400 × 300 canvas shown 1:1 holding a vector layer (or, for pixels, its pixel layer), the
/// brush the brush tool starts with (a stock round brush with size pressure) in `mode` at `px`
/// pixels, changed by `change`.
fn editor(mode: BrushMode, px: f32, change: &dyn Fn(&mut BrushSettings)) -> Editor {
    let mut p = Project::new("t", 400, 300, 24);
    if mode != BrushMode::Pixel {
        let v = p.new_vector_layer("Vector");
        p.scenes[0].layers[0].drawings[0].layers = vec![v];
    }
    let mut e = Editor::new(p);
    e.set_viewport(Viewport { width: 400.0, height: 300.0, density: 1.0, insets: [0.0; 4] });
    e.view = tooncraft_engine::view::View::from_affine(Affine::IDENTITY);
    e.tap_tool(Tool::Brush);
    let id = e.tool_brush().brush.clone();
    if let Some(b) = e.library.find(&id).and_then(|(c, b)| e.library.get_mut(c, b)) {
        b.mode = mode;
        change(b);
    }
    let size = e.brush().slider_for_px(px);
    e.set_brush_size(size);
    e.set_colour(Rgba::BLACK);
    e
}

/// A pen's sample of a tap: how far it is from where the pen went down (pixels), its pressure
/// and when (milliseconds). The last is the lift, its pressure as the system gives it (0 for none).
type Tap = Vec<(f32, f32, f32, f64)>;

/// Taps as a pen gives them: down and up within 4 to 72 ms, a sample every 4 or 8, the pressure
/// rising from light (and maybe easing off), the pen standing still or wobbling up to 3 pixels;
/// the lift with no pressure or the last.
fn taps() -> Vec<Tap> {
    let mut seed = 0x9e37_79b9_7f4a_7c15u64;
    let mut next = move || {
        seed ^= seed << 13;
        seed ^= seed >> 7;
        seed ^= seed << 17;
        (seed >> 40) as f32 / (1u64 << 24) as f32
    };
    let mut out: Vec<Tap> = vec![
        // standing still: no samples between, and samples of a rising pressure
        vec![(0.0, 0.0, 0.3, 0.0), (0.0, 0.0, 0.3, 30.0)],
        vec![(0.0, 0.0, 0.1, 0.0), (0.0, 0.0, 0.4, 4.0), (0.0, 0.0, 0.7, 8.0), (0.0, 0.0, 0.0, 12.0)],
    ];
    for k in 0..30 {
        let moves = 1 + (next() * 8.0) as usize;
        let every = if k % 3 == 0 { 8.0 } else { 4.0 };
        let wobble = [0.0f32, 0.3, 1.0, 2.0][k % 4];
        let (first, top) = (0.05 + 0.35 * next(), 0.3 + 0.6 * next());
        let (mut x, mut y) = (0.0f32, 0.0f32);
        let mut tap = vec![(0.0, 0.0, first, 0.0)];
        for m in 1..=moves {
            x = (x + wobble * (2.0 * next() - 1.0)).clamp(-1.5, 1.5);
            y = (y + wobble * (2.0 * next() - 1.0)).clamp(-1.5, 1.5);
            let rise = (m as f32 / moves as f32).min(1.0);
            let pressure = first + (top - first) * rise * (1.0 - 0.3 * next());
            tap.push((x, y, pressure, m as f64 * every));
        }
        let lift = if k % 2 == 0 { 0.0 } else { tap.last().map_or(0.0, |s| s.2) };
        tap.push((x, y, lift, (moves + 1) as f64 * every));
        out.push(tap);
    }
    out
}

/// What a tap left on the layer: the pixels inked (over half covered) and the box round them
/// (left, top, right, bottom), none when it left nothing; and how many shapes the layer holds.
fn tapped(e: &mut Editor, tap: &Tap) -> (usize, Option<[u32; 4]>, usize) {
    let (x0, y0) = (200.3, 150.6);
    let mut t = Touches::default();
    let n = tap.len();
    for (k, &(dx, dy, pressure, ms)) in tap.iter().enumerate() {
        let phase = match k {
            0 => Phase::Down,
            _ if k + 1 == n => Phase::Up,
            _ => Phase::Move,
        };
        let ev = PointerEvent {
            id: 1,
            phase,
            kind: PointerKind::Pen,
            x: x0 + dx,
            y: y0 + dy,
            pressure,
            radius: 0.0,
            tilt: 0.0,
            orientation: 0.0,
            time: ms / 1000.0,
        };
        t.handle(e, ev);
    }
    let Some(l) = e.current_drawing().and_then(|d| d.layers.first()) else { return (0, None, 0) };
    let shapes = l.vector.as_ref().map_or(0, |a| a.shapes.len());
    let (mut count, mut b) = (0usize, None::<[u32; 4]>);
    for y in 0..300 {
        for x in 0..400 {
            if l.pixels.pixel(x, y)[3] > 127 {
                count += 1;
                b = Some(b.map_or([x, y, x, y], |[a, c, d, f]| [a.min(x), c.min(y), d.max(x), f.max(y)]));
            }
        }
    }
    (count, b, shapes)
}

/// Every tap with the Vector Shape brush (`px` pixels, changed by `change`) leaves the dot the
/// same brush laying pixels leaves: one shape inking at least three fifths of the pixels the
/// pixel brush's dot does (one of four pixels or fewer: something), its box within 3 pixels of
/// that dot's. (A dot of a single pixel traces to no outline at all and is let go, as the outline
/// of four points or fewer always is.) Returns those that didn't; prints what the taps left.
fn dots(what: &str, px: f32, change: &dyn Fn(&mut BrushSettings)) -> Vec<String> {
    let mut bad = Vec::new();
    let (mut kept, mut gone, mut counted, mut least, mut shares) = (0usize, 0usize, 0usize, f32::MAX, 0.0f32);
    let (mut widest, mut pixel_widest) = (0u32, 0u32);
    let all = taps();
    for (k, tap) in all.iter().enumerate() {
        let (pixel_ink, pixel_box, _) = tapped(&mut editor(BrushMode::Pixel, px, change), tap);
        let (ink, ink_box, shapes) = tapped(&mut editor(BrushMode::VectorShape, px, change), tap);
        let Some(p) = pixel_box.filter(|_| pixel_ink >= 2) else { continue };
        counted += 1;
        pixel_widest = pixel_widest.max((p[2] - p[0] + 1).max(p[3] - p[1] + 1));
        let Some(b) = ink_box else {
            gone += 1;
            bad.push(format!("{what}, tap {k}: nothing left where the pixel brush inks {pixel_ink} px"));
            continue;
        };
        kept += 1;
        let share = ink as f32 / pixel_ink as f32;
        least = least.min(share);
        shares += share;
        widest = widest.max((b[2] - b[0] + 1).max(b[3] - b[1] + 1));
        let within = b[0] + 3 >= p[0] && b[1] + 3 >= p[1] && b[2] <= p[2] + 3 && b[3] <= p[3] + 3;
        // (a dot of a few pixels may come out a pixel more or less)
        let enough = if pixel_ink <= 4 { ink >= 1 } else { share >= 0.6 };
        if shapes != 1 || !enough || !within {
            bad.push(format!(
                "{what}, tap {k}: {shapes} shape(s), {ink} px inked against the pixel brush's {pixel_ink}, box {b:?} against {p:?}"
            ));
        }
    }
    println!(
        "{what}, {px} px: {kept} of {counted} taps left a dot, {gone} nothing; inked {:.0} % of the pixel brush's dot on average (least {:.0} %); widest {widest} px against the pixel brush's {pixel_widest}",
        if kept > 0 { shares / kept as f32 * 100.0 } else { 0.0 },
        if kept > 0 { least * 100.0 } else { 0.0 }
    );
    bad
}

/// A high vector smoothing fits a shape's outline loosely: a whole dot came within the tolerance
/// of one curve.
#[test]
fn a_tap_with_a_high_vector_smoothing_leaves_a_dot() {
    let mut bad = Vec::new();
    for smoothing in [0.3f32, 0.5, 1.0] {
        for px in [12.0f32, 30.0] {
            bad.extend(dots(&format!("vector smoothing {smoothing}"), px, &|b| b.vector_smoothing = smoothing));
        }
    }
    assert!(bad.is_empty(), "{bad:#?}");
}

/// Full size pressure: a light tap lays a dot of a few pixels, within even the stock brush's
/// tolerance of one curve.
#[test]
fn a_light_tap_with_size_pressure_leaves_a_dot() {
    let mut bad = Vec::new();
    for px in [12.0f32, 30.0] {
        bad.extend(dots("size pressure 1", px, &|b| b.size_pressure = 1.0));
    }
    bad.extend(dots("the stock brush", 12.0, &|_| {}));
    assert!(bad.is_empty(), "{bad:#?}");
}

/// Size by speed: a tap hardly moving lays the smallest stamps.
#[test]
fn a_tap_with_size_speed_leaves_a_dot() {
    let mut bad = Vec::new();
    for px in [12.0f32, 30.0] {
        bad.extend(dots("size speed 1", px, &|b| {
            b.size_pressure = 0.0;
            b.size_speed = 1.0;
        }));
    }
    assert!(bad.is_empty(), "{bad:#?}");
}
