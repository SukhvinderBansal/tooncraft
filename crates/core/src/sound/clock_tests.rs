//! Playback's picture against its sound, modelled with numbers: a minute of a scene whose sound's
//! every sample says its own time, played through a modelled output (a buffer fed in pieces, a
//! latency past it, a device clock a little off the processor's, timestamps when asked) and a
//! modelled display (60 a second, each frame up to 3 ms late) whose frames sometimes take two or
//! three frame times to draw.
//!
//! At each display frame the sound heard then is read from the samples themselves, and the frame
//! shown is measured against it: the sound should lie within half a frame of the frame shown, with
//! no drift growing over the minute, through loops and moves.

use super::*;
use crate::editor::Editor;
use tooncraft_engine::audio::{Pcm, to_i16};
use tooncraft_engine::playback::{Loop, frame_time};
use tooncraft_engine::project::Project;

/// The sound: a minute and a bit whose samples say their own time, as t / [`SPAN`].
const SECONDS: f64 = 62.0;
const SPAN: f64 = 64.0;

fn clock_sound() -> Pcm {
    let n = (SECONDS * 44_100.0) as usize;
    Pcm::new(44_100, 1, (0..n).map(|i| to_i16((i as f64 / 44_100.0 / SPAN) as f32)).collect())
}

/// A modelled sound output: the deck's frames taken `chunk` at a time as soon as the piece before
/// has gone into a buffer of `buffer` frames, played out on the device's clock (`rate` off the
/// processor's by `off`) from time 0, and heard `after` seconds past leaving the buffer. After each
/// piece it gives the device's timestamp when the deck asks, if it `tells`.
struct Output {
    rate: u32,
    chunk: usize,
    buffer: usize,
    after: f64,
    off: f64,
    tells: bool,
    /// The left channel of every frame given, by output frame.
    given: Vec<f32>,
}

impl Output {
    fn new(tells: bool) -> Output {
        Output { rate: 48_000, chunk: 512, buffer: 4096, after: 0.1, off: 80e-6, tells, given: Vec::new() }
    }

    /// What the app reckons its latency to be from its buffer alone.
    fn reckoned(&self) -> f64 {
        (self.buffer + self.chunk) as f64 / f64::from(self.rate)
    }

    fn device_rate(&self) -> f64 {
        f64::from(self.rate) * (1.0 + self.off)
    }

    /// When piece `k` is made: as soon as the one before it has gone into the buffer.
    fn made_at(&self, k: usize) -> f64 {
        (k * self.chunk).saturating_sub(self.buffer) as f64 / self.device_rate()
    }

    /// The output frame heard at time `t` (not whole; below 0 before the first).
    fn heard_at(&self, t: f64) -> f64 {
        (t - self.after) * self.device_rate()
    }

    /// Brings the output to time `t`.
    fn run_to(&mut self, deck: &Mutex<Deck>, t: f64) {
        loop {
            let at = self.made_at(self.given.len() / self.chunk);
            if at > t {
                break;
            }
            let mut d = deck.lock();
            let out = d.render(self.chunk, at);
            self.given.extend(out.iter().step_by(2));
            let i = self.heard_at(at).floor();
            if self.tells && i >= 0.0 && d.wants_told(at) {
                d.presented(i, self.after + i / self.device_rate(), at);
            }
        }
    }

    /// The scene time the sound heard at `t` says, if it was given from output frame `from` on
    /// (and isn't the silence of a way back).
    fn scene_time_heard(&self, t: f64, from: u64) -> Option<f64> {
        let i = self.heard_at(t).floor();
        if i < from as f64 {
            return None;
        }
        let v = *self.given.get(i as usize)?;
        (v != 0.0).then(|| f64::from(v) * SPAN)
    }
}

/// How long drawing a frame takes, in frame times (the `n`th frame drawn).
type Drawing = fn(u64) -> f64;

/// Mostly quick, now and then two or three frame times: 0.9 on the whole.
fn sometimes_slow(n: u64) -> f64 {
    match n % 10 {
        3 => 2.0,
        7 => 3.0,
        _ => 0.5,
    }
}

/// A slow device: every frame a frame time, now and then two or three: 1.3 on the whole.
fn slow_device(n: u64) -> f64 {
    match n % 10 {
        3 => 2.0,
        7 => 3.0,
        _ => 1.0,
    }
}

struct Model {
    /// The clip's frames a second (whole or not).
    rate: f64,
    lp: Loop,
    drawing: Drawing,
    /// The device tells when it is heard.
    tells: bool,
    /// The picture follows the sound's clock (else on its own, as before).
    follow: bool,
    /// Frames moved to while playing: at time, to frame (at most one a display frame, as a finger
    /// scrubbing).
    moves: Vec<(f64, u32)>,
    /// Paused at this time (else played to its end).
    pause: Option<f64>,
}

/// What a played minute measured.
#[derive(Debug, Default)]
struct Measured {
    /// Display frames at which the sound heard was measured against the frame shown.
    measured: u32,
    /// The farthest the sound heard was from the frame shown (seconds past its ends).
    worst: f64,
    /// How far the sound heard was past the frame shown's ends (seconds; below 0 behind its
    /// start, 0 within it), on average over the first and the last ten seconds played.
    first: f64,
    last: f64,
    /// Frames shown and frames left out.
    shown: u64,
    left_out: u64,
    /// What the log said of the play.
    line: String,
}

impl Measured {
    fn drift(&self) -> f64 {
        self.last - self.first
    }

    fn told(&self, what: &str) -> String {
        format!(
            "{what}: {} measured, worst {:.1} ms off the frame shown, on average {:.1} ms off (first 10 s) → \
             {:.1} ms (last 10 s), drift {:.1} ms, {} frames shown, {} left out",
            self.measured,
            self.worst * 1000.0,
            self.first * 1000.0,
            self.last * 1000.0,
            self.drift() * 1000.0,
            self.shown,
            self.left_out
        )
    }
}

/// The 60 s scene at `rate` played from frame 1 as the model says; measured at every display
/// frame from when the sound of the run shown is heard.
fn play(m: &Model) -> Measured {
    let whole = m.rate.round() as u32;
    let mut project = Project::new("P", 64, 48, whole);
    if (m.rate - f64::from(whole)).abs() > 1e-9 {
        project.scenes[0].exact_fps = tooncraft_engine::project::exact_rate(m.rate);
    }
    let mut e = Editor::new(project);
    assert!(e.import_sound("Clock", &clock_sound(), false));
    e.looping = m.lp;
    let mut sync = SoundSync::default();
    let mut out = Output::new(m.tells);
    sync.out.deck.lock().set_output(out.rate, out.reckoned());
    sync.sync(&mut e, false, 0.0);
    // the output runs from the scene's opening; play pressed a second on
    let mut t = 1.0;
    out.run_to(&sync.out.deck, t);
    let ((), lines) = crate::applog::notes::capture::captured(|| {
        e.play_pause(t);
        sync.sync(&mut e, false, t);
    });
    assert!(lines.is_empty(), "{lines:?}");
    let dt = frame_time(m.rate);
    let display = 1.0 / 60.0;
    let began = t;
    let mut got = Measured::default();
    let (mut early, mut late) = (Vec::new(), Vec::new());
    let mut moves = m.moves.iter().peekable();
    let mut drawn = 0u64;
    let mut ticks = 0;
    // the display's frames come up to 3 ms late, as a system's do (a fixed run of numbers)
    let mut seed = 0x2545_f491_4f6c_dd1d_u64;
    let mut late_by = move || {
        seed = seed.wrapping_mul(6_364_136_223_846_793_005).wrapping_add(1_442_695_040_888_963_407);
        (seed >> 11) as f64 / (1u64 << 53) as f64 * 0.003
    };
    let ((), lines) = crate::applog::notes::capture::captured(|| {
        while e.playing() {
            ticks += 1;
            assert!(ticks < 10_000, "played on past its end");
            out.run_to(&sync.out.deck, t);
            // a finger moving the frame while playing (the session tells the sound after it)
            if let Some(&&(at, to)) = moves.peek()
                && t >= at
            {
                moves.next();
                e.go_to_frame(to);
                sync.sync(&mut e, false, t);
            }
            if m.pause.is_some_and(|p| t >= p) {
                e.play_pause(t);
                sync.sync(&mut e, false, t);
                break;
            }
            // a display frame: as the session's tick
            let before_frame = e.frame();
            let heard = if m.follow { sync.out.heard(t) } else { None };
            let before = e.playback_place();
            e.tick_heard(t, heard);
            let after = e.playback_place();
            sync.watch.tick(before, after, heard);
            sync.sync(&mut e, false, t);
            if before.0 == after.0 {
                got.left_out += after.1.saturating_sub(before.1).saturating_sub(1);
            }
            // the sound heard against the frame shown
            let from = sync.out.deck.lock().clock.map_or(u64::MAX, |c| c.index);
            if let Some(s) = out.scene_time_heard(t, from) {
                let (start, end) = (f64::from(e.frame() - 1) * dt, f64::from(e.frame()) * dt);
                let off = if s < start {
                    s - start
                } else if s > end {
                    s - end
                } else {
                    0.0
                };
                got.worst = got.worst.max(off.abs());
                got.measured += 1;
                if t - began < 10.0 {
                    early.push(off);
                } else if t - began > 50.0 {
                    late.push(off);
                }
            }
            // the frame shown is drawn before the next display frame can come
            let busy = if e.frame() != before_frame {
                drawn += 1;
                (m.drawing)(drawn) * dt
            } else {
                0.0
            };
            let next = t + busy.max(display * 0.5);
            t = (next / display).ceil() * display + late_by();
        }
    });
    got.shown = drawn;
    let mean = |v: &[f64]| if v.is_empty() { 0.0 } else { v.iter().sum::<f64>() / v.len() as f64 };
    (got.first, got.last) = (mean(&early), mean(&late));
    got.line = lines.join("\n");
    got
}

fn model(rate: f64, drawing: Drawing) -> Model {
    Model { rate, lp: Loop::default(), drawing, tells: true, follow: true, moves: Vec::new(), pause: None }
}

/// The picture follows the sound's clock: at 12, 24, 30 and 29.97 frames a second, with a
/// drawing that is sometimes slow and on a slow device, the sound heard at every display frame
/// is within half a frame of the frame shown, and the offset is the same at the minute's end as
/// at its start. On its own clock (as before), slow frames left it behind the sound and further
/// behind as the minute went on.
#[test]
fn a_minute_with_sound_keeps_the_frame_shown_with_the_sound_heard() {
    for rate in [12.0, 24.0, 30.0, 30_000.0 / 1001.0] {
        let dt = frame_time(rate);
        for (name, drawing) in [("sometimes slow", sometimes_slow as Drawing), ("slow device", slow_device as Drawing)]
        {
            let after = play(&model(rate, drawing));
            let before = play(&Model { tells: false, follow: false, ..model(rate, drawing) });
            eprintln!("{rate:.3} fps, {name}");
            eprintln!("  {}", before.told("own clock (before)"));
            eprintln!("  {}", after.told("sound's clock"));
            assert!(after.measured > 400, "{}", after.measured);
            assert!(after.worst <= dt / 2.0, "{rate} fps {name}: {}", after.told("worst"));
            assert!(after.drift().abs() < 0.001, "{rate} fps {name}: {}", after.told("drift"));
            // slow frames are left out, not waited for
            assert!(after.left_out > 0, "{}", after.told("left out"));
            // the log says how it went
            assert!(after.line.contains("told by the device") && after.line.contains("left out"), "{}", after.line);
            // as before: out of step by more than half a frame; on the slow device the picture
            // further behind the sound as it went on
            assert!(before.worst > dt / 2.0, "{}", before.told("before"));
            if name == "slow device" {
                assert!(before.drift() > 1.0, "{}", before.told("before"));
            }
        }
    }
}

/// Without the device's timestamps the latency is reckoned from the buffer alone: off by what lies
/// past it (here 89 ms, the picture that much ahead), but the picture still keeps to the sound's
/// own clock, so the offset doesn't grow (its average over ten seconds moves only with where the
/// display's frames fall, the device's clock 80 ppm off: within a quarter of a frame).
#[test]
fn a_device_that_tells_nothing_still_keeps_the_picture_from_drifting() {
    let got = play(&Model { tells: false, ..model(24.0, slow_device) });
    eprintln!("{}", got.told("reckoned latency"));
    eprintln!("{}", got.line);
    let dt = frame_time(24.0);
    assert!(got.drift().abs() < dt / 4.0, "{}", got.told("drift"));
    let out = Output::new(false);
    let past = out.after - out.chunk as f64 / f64::from(out.rate);
    assert!(got.worst > past - 0.002 && got.worst < past + 0.002, "{} {past}", got.told("worst"));
    assert!(got.first < -(past - dt) && got.first > -past, "{} {past}", got.told("first"));
    assert!(got.line.contains("reckoned from its buffer"), "{}", got.line);
}

/// Loops round and round and back and forth over two seconds for the minute: in step at every
/// display frame the sound is heard (silent on the way back).
#[test]
fn loops_stay_in_step_for_the_minute() {
    for mode in [LoopMode::Normal, LoopMode::Boomerang] {
        let lp = Loop { enabled: true, start: Some(25), end: Some(72), mode };
        let rate = 24.0;
        let got = play(&Model { lp, pause: Some(61.0), ..model(rate, sometimes_slow) });
        eprintln!("{mode:?}: {}", got.told("loop"));
        // (back and forth is silent half the time)
        assert!(got.measured > 500, "{}", got.measured);
        assert!(got.worst <= frame_time(rate) / 2.0, "{mode:?}: {}", got.told("worst"));
        assert!(got.drift().abs() < 0.001, "{mode:?}: {}", got.told("drift"));
    }
}

/// Moved while playing: a tap on frame 300 at 20 s, then a finger scrubbing from 600 on by two a
/// display frame for half a second at 40 s. The sound starts again at each, and once what was
/// queued before is heard the frame shown is with it again.
#[test]
fn moving_the_frame_while_playing_moves_the_sound_with_it() {
    let rate = 24.0;
    let mut moves = vec![(21.0, 300)];
    moves.extend((0..30).map(|k| (41.0 + f64::from(k) / 60.0, 600 + 2 * k)));
    let got = play(&Model { moves, pause: Some(70.0), ..model(rate, sometimes_slow) });
    eprintln!("{}", got.told("moved"));
    eprintln!("{}", got.line);
    assert!(got.measured > 1000, "{}", got.measured);
    assert!(got.worst <= frame_time(rate) / 2.0, "{}", got.told("worst"));
    assert!(got.line.contains("moved 31 times while playing"), "{}", got.line);
}
