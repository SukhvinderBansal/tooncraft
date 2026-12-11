//! What a new renderer makes as a canvas opens (each project opened makes one, on a new surface):
//! the canvas's shader modules and pipelines alone, each module once, the effects' made as they
//! are first drawn (see tests/effects.rs); and how long it takes, on this machine's GPU and on
//! OpenGL.

#![allow(clippy::unwrap_used, clippy::expect_used, clippy::panic, clippy::indexing_slicing)]

use std::sync::Arc;
use std::time::{Duration, Instant};

use tooncraft_engine::brush::BlendMode;
use tooncraft_engine::layered::Layered;
use tooncraft_engine::raster::Raster;
use tooncraft_gpu::blur::Blur;
use tooncraft_gpu::stamps::Stamps;
use tooncraft_gpu::{Frame, FrameLayer, Gpu, Renderer, ShadersMade, UNMOVED, wgpu};

mod opengl_thread;

fn gpu_on(backends: wgpu::Backends) -> Option<Gpu> {
    match Gpu::headless_on(backends) {
        Ok(g) => {
            g.device.on_uncaptured_error(Arc::new(|e| panic!("GPU error: {e}")));
            Some(g)
        }
        Err(e) => {
            eprintln!("skipped on {backends:?}: {e}");
            None
        }
    }
}

/// A new renderer makes the canvas's nine pipelines from six shader modules, each read once for
/// all the pipelines drawing with it, and none of the effects' twelve (each made as its pass is
/// first drawn). It made 21 pipelines from 21 modules before: a tablet's GPU took seconds over
/// them as each project opened, the canvas black meanwhile.
#[test]
fn a_new_renderer_makes_the_canvas_pipelines_alone_each_module_once() {
    let Some(gpu) = Gpu::headless().ok() else {
        eprintln!("skipped: no GPU");
        return;
    };
    let r = Renderer::new(&gpu.device, wgpu::TextureFormat::Rgba8Unorm);
    let made = r.shaders_made();
    eprintln!("a new renderer made {} shader modules and {} pipelines", made.modules, made.pipelines);
    assert_eq!(made, ShadersMade { modules: 6, pipelines: 9 });
}

/// The longest a new renderer may take on a PC's GPU, its first in the process and its first
/// frame drawn and read back (much of it the process's first work on the device).
const NEW_TAKES_AT_MOST: Duration = Duration::from_millis(1500);

/// How long a new renderer takes to make, on `gpu`: the first in the process, the quickest of five
/// after it, its first frame (a small canvas, read back), and what comes later: every effect's
/// pipeline (what the first effects drawn make), the effects' blurs' and the brush stamps' compute
/// pipelines. Printed; how long the first renderer and its first frame took.
fn timings_on(gpu: &Gpu) -> Duration {
    let info = gpu.adapter.get_info();
    let format = wgpu::TextureFormat::Rgba8Unorm;
    let started = Instant::now();
    let mut r = Renderer::new(&gpu.device, format);
    let first = started.elapsed();
    let mut ink = Raster::new(256, 256);
    ink.paste(0, 0, 256, 256, &vec![200u8; 256 * 256 * 4]);
    let frame = Frame {
        canvas: (256, 256),
        paper: Some([1.0, 1.0, 1.0]),
        paper_infinite: false,
        layers: vec![Layered::One(FrameLayer {
            nested: None,
            id: 1,
            pixels: &ink,
            opacity: 1.0,
            tint: None,
            transform: UNMOVED,
            nearest: false,
            blend: BlendMode::Normal,
        })],
        selection: None,
        revision: 1,
    };
    let target = gpu.device.create_texture(&wgpu::TextureDescriptor {
        label: Some("window"),
        size: wgpu::Extent3d { width: 256, height: 256, depth_or_array_layers: 1 },
        mip_level_count: 1,
        sample_count: 1,
        dimension: wgpu::TextureDimension::D2,
        format,
        usage: wgpu::TextureUsages::RENDER_ATTACHMENT | wgpu::TextureUsages::COPY_SRC,
        view_formats: &[],
    });
    let view = target.create_view(&wgpu::TextureViewDescriptor::default());
    let commands = r.render(&gpu.device, &gpu.queue, &frame, &view, (256, 256), UNMOVED, [0.2, 0.2, 0.2, 1.0]);
    gpu.queue.submit([commands]);
    let shown = tooncraft_gpu::read_texture(gpu, &target, 256, 256).unwrap();
    let with_frame = started.elapsed();
    assert!(shown.iter().any(|&b| b != 0), "nothing drawn");
    let after = (0..5)
        .map(|_| {
            let started = Instant::now();
            drop(Renderer::new(&gpu.device, format));
            started.elapsed()
        })
        .min()
        .unwrap_or_default();
    let started = Instant::now();
    r.ready_effects(&gpu.device);
    let effects = started.elapsed();
    let started = Instant::now();
    let blur = Blur::new(gpu).is_some();
    let blurs = started.elapsed();
    let started = Instant::now();
    let stamps = Stamps::new(gpu).is_ok();
    let stamped = started.elapsed();
    let ms = |d: Duration| d.as_secs_f64() * 1000.0;
    println!(
        "{:?} {}: a new renderer {:.1} ms first ({:.1} ms with its first frame), {:.1} ms after; made then \
         {:?}; every effect's pipeline {:.1} ms; the blurs' {:.1} ms ({blur}), the stamps' {:.1} ms ({stamps})",
        info.backend,
        info.name,
        ms(first),
        ms(with_frame),
        ms(after),
        Renderer::new(&gpu.device, format).shaders_made(),
        ms(effects),
        ms(blurs),
        ms(stamped),
    );
    with_frame
}

/// How long a new renderer takes, on this machine's GPU and on OpenGL where it is to be had (see
/// [`timings_on`]). A timing: run alone, in release (`--release -- --ignored --nocapture`).
#[test]
#[ignore = "a timing: run alone, in release"]
fn a_new_renderer_takes() {
    let usual = gpu_on(wgpu::Backends::PRIMARY).map(|gpu| timings_on(&gpu));
    let gl = opengl_thread::on_lasting_thread(|| gpu_on(wgpu::Backends::GL).map(|gpu| timings_on(&gpu)));
    // (each measured before either is judged)
    for took in [usual, gl].into_iter().flatten() {
        assert!(took <= NEW_TAKES_AT_MOST, "{took:?}");
    }
}
