//! Playback: stepping through the frames at the clip's rate, once or in a loop (round and round,
//! or back and forth), and the jumps to either end.
//!
//! Without sound every frame is shown: each tick due moves on by one frame, never more, so frames
//! that take longer to draw than their time slow playback down rather than leave drawings out. The
//! ticks keep to the clip's rate from when playback started (a frame drawn quickly after slow ones
//! comes sooner, to get back to time), but no more than [`MOST_BEHIND`] behind: further back (the
//! app away, or a long run of slow frames) the clock starts again from now.
//!
//! While sound plays, the sound is the clock: each tick is told how much of this play's sound has
//! been heard ([`Player::tick_heard`]) and shows the frame that sound belongs to, leaving out the
//! frames a slow drawing let pass and holding a frame the sound hasn't reached yet, so the picture
//! never drifts from what is heard.

/// How a loop runs.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum LoopMode {
    /// Round and round.
    Normal,
    /// Back and forth.
    Boomerang,
}

/// The loop's settings: off by default, over the whole clip unless a start or end is set.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Loop {
    pub enabled: bool,
    pub start: Option<u32>,
    pub end: Option<u32>,
    pub mode: LoopMode,
}

impl Default for Loop {
    fn default() -> Loop {
        Loop { enabled: false, start: None, end: None, mode: LoopMode::Normal }
    }
}

impl Loop {
    /// The frames playback runs over: the loop's when it is on, else the whole clip.
    pub fn range(&self, clip_length: u32) -> (u32, u32) {
        let len = clip_length.max(1);
        if !self.enabled {
            return (1, len);
        }
        let lo = self.start.unwrap_or(1).clamp(1, len);
        let hi = self.end.unwrap_or(len).clamp(1, len);
        if lo <= hi { (lo, hi) } else { (hi, lo) }
    }

    /// Where fast reverse jumps: the loop's start when it is on and has one (frame 1 from at or
    /// before it), else frame 1.
    pub fn reverse_target(&self, frame: u32) -> u32 {
        match self.start.filter(|_| self.enabled) {
            Some(start) if frame > start => start.max(1),
            _ => 1,
        }
    }

    /// Where fast forward jumps: the loop's end when it is on and has one (the last frame from at
    /// or after it), else the last frame.
    pub fn forward_target(&self, frame: u32, clip_length: u32) -> u32 {
        let last = clip_length.max(1);
        match self.end.filter(|_| self.enabled) {
            Some(end) if frame < end => end.clamp(1, last),
            _ => last,
        }
    }
}

/// The playback clock.
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct Player {
    playing: bool,
    /// +1 forward, −1 back (a boomerang on its way back).
    step: i32,
    /// When the next frame is due, seconds.
    due: f64,
    /// The frame playback started from.
    from: u32,
    /// Which run of frames this is: a new one each time playback starts or is moved while it
    /// plays (the sound started again with it tells the same number).
    run: u64,
    /// Frames stepped since this run began.
    steps: u64,
    /// The frame the clock last showed (one moved by anything else is a move while playing).
    shown: u32,
}

impl Player {
    pub fn is_playing(&self) -> bool {
        self.playing
    }

    /// The frame playback started from.
    pub fn started_from(&self) -> u32 {
        self.from
    }

    /// Starts playing at time `now` (seconds) from `frame`, `rate` frames a second (the clip's,
    /// whole or not); returns the frame to show first. From the last frame of the range (or
    /// outside it) playback starts again at its first.
    pub fn play(&mut self, now: f64, frame: u32, rate: f64, clip_length: u32, lp: &Loop) -> u32 {
        let (lo, hi) = lp.range(clip_length);
        let first = if frame >= hi || frame < lo { lo } else { frame };
        let run = self.run.wrapping_add(1);
        *self =
            Player { playing: true, step: 1, due: now + frame_time(rate), from: frame, run, steps: 0, shown: first };
        first
    }

    pub fn pause(&mut self) {
        self.playing = false;
    }

    /// This run of frames (see [`Player::moved`]).
    pub fn run(&self) -> u64 {
        self.run
    }

    /// Frames stepped since this run began.
    pub fn steps(&self) -> u64 {
        self.steps
    }

    /// The frame the clock last showed.
    pub fn shown(&self) -> u32 {
        self.shown
    }

    /// The frame (now `frame`) or what playback runs over was changed while playing, at time
    /// `now`: a new run starts there, going forward, its sound started again with it.
    pub fn moved(&mut self, now: f64, frame: u32, rate: f64) {
        if !self.playing {
            return;
        }
        self.run = self.run.wrapping_add(1);
        self.steps = 0;
        self.step = 1;
        self.shown = frame;
        if now.is_finite() {
            self.due = now + frame_time(rate);
        }
    }

    /// The frame to show at time `now`, from `frame`: the next one once its time has come (one
    /// frame a tick however late: none is left out). Without a loop, playback stops on the
    /// range's last frame.
    pub fn tick(&mut self, now: f64, frame: u32, rate: f64, clip_length: u32, lp: &Loop) -> u32 {
        self.tick_heard(now, frame, rate, clip_length, lp, None)
    }

    /// [`Player::tick`], with `heard`: how much of this run's sound has been heard by now (seconds,
    /// counted as the frames are: from the run's first frame). Given, the frame shown is the one
    /// that sound belongs to: frames a slow drawing let pass are left out, and a frame the sound
    /// hasn't reached yet is held.
    pub fn tick_heard(
        &mut self,
        now: f64,
        frame: u32,
        rate: f64,
        clip_length: u32,
        lp: &Loop,
        heard: Option<f64>,
    ) -> u32 {
        if !self.playing || !now.is_finite() {
            return frame;
        }
        let (lo, hi) = lp.range(clip_length);
        let dt = frame_time(rate);
        let mut f = frame.clamp(lo, hi);
        if let Some(heard) = heard.filter(|h| h.is_finite() && *h >= 0.0) {
            // the frames the sound has gone through since the run began
            // (a cast past u64's reach holds at its end)
            let due = (heard / dt + FRAME_EDGE).floor() as u64;
            if due > self.steps {
                f = self.advance(f, due - self.steps, lo, hi, lp);
                self.steps = due;
            }
            // (the next frame comes when the sound reaches it; on its own time if it stops telling)
            self.due = now + ((self.steps as f64 + 1.0) * dt - heard).clamp(0.0, dt);
            self.shown = f;
            return f;
        }
        // far behind: carry on from now rather than race to catch up
        if now - self.due > MOST_BEHIND {
            self.due = now;
        }
        if now >= self.due {
            self.due += dt;
            f = self.next(f, lo, hi, lp);
            self.steps = self.steps.saturating_add(1);
        }
        self.shown = f;
        f
    }

    /// The frame after `f` within `lo..=hi`, round, back or stopping as the loop says.
    fn next(&mut self, f: u32, lo: u32, hi: u32, lp: &Loop) -> u32 {
        if !self.playing {
            return f;
        }
        let next = i64::from(f) + i64::from(self.step);
        let f = if next > i64::from(hi) || next < i64::from(lo) {
            match (lp.enabled, lp.mode) {
                (true, LoopMode::Normal) => lo,
                (true, LoopMode::Boomerang) => {
                    self.step = -self.step;
                    (i64::from(f) + i64::from(self.step)).clamp(i64::from(lo), i64::from(hi)) as u32
                }
                (false, _) => {
                    self.playing = false;
                    hi
                }
            }
        } else {
            next as u32
        };
        if !lp.enabled && f == hi {
            self.playing = false;
        }
        f
    }

    /// `n` frames on from `f` (whole rounds of a loop left out: they end where they began).
    fn advance(&mut self, mut f: u32, n: u64, lo: u32, hi: u32, lp: &Loop) -> u32 {
        let span = u64::from(hi.saturating_sub(lo));
        let round = if lp.enabled && lp.mode == LoopMode::Boomerang { (2 * span).max(1) } else { span + 1 };
        let n = if n > round { round + n % round } else { n };
        for _ in 0..n {
            if !self.playing {
                break;
            }
            f = self.next(f, lo, hi, lp);
        }
        f
    }

    /// Seconds until the next frame is due (0 when not playing).
    pub fn wait(&self, now: f64) -> f64 {
        if self.playing { (self.due - now).max(0.0) } else { 0.0 }
    }
}

/// How far behind its clock playback may fall (seconds) before it starts again from now.
pub const MOST_BEHIND: f64 = 0.5;

/// A sound heard this close (in frames) to a frame's start counts as there: times added up in
/// seconds come out a hair short.
const FRAME_EDGE: f64 = 1e-6;

/// One frame's time at `rate` frames a second (at least 1).
pub fn frame_time(rate: f64) -> f64 {
    if rate.is_finite() { 1.0 / rate.max(1.0) } else { 1.0 }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn plays_once_through_and_stops_on_the_last_frame() {
        let lp = Loop::default();
        let mut p = Player::default();
        // from the last frame it starts again at 1
        assert_eq!(p.play(0.0, 4, 24.0, 4, &lp), 1);
        let dt = frame_time(24.0);
        assert_eq!(p.tick(dt * 0.5, 1, 24.0, 4, &lp), 1);
        assert_eq!(p.tick(dt * 1.01, 1, 24.0, 4, &lp), 2);
        // late: the next frame, not the one the time would say
        assert_eq!(p.tick(dt * 3.01, 2, 24.0, 4, &lp), 3);
        assert_eq!(p.tick(dt * 3.02, 3, 24.0, 4, &lp), 4);
        assert!(!p.is_playing());
        assert_eq!(p.tick(dt * 9.0, 4, 24.0, 4, &lp), 4);
        assert_eq!(p.started_from(), 4);
    }

    #[test]
    fn a_loop_runs_round_or_back_and_forth() {
        let lp = Loop { enabled: true, start: Some(2), end: Some(4), mode: LoopMode::Normal };
        let mut p = Player::default();
        assert_eq!(p.play(0.0, 1, 10.0, 9, &lp), 2);
        let mut f = 2;
        let mut seen = vec![];
        for i in 1..=5 {
            f = p.tick(0.1 * f64::from(i) + 1e-6, f, 10.0, 9, &lp);
            seen.push(f);
        }
        assert_eq!(seen, vec![3, 4, 2, 3, 4]);
        let bo = Loop { mode: LoopMode::Boomerang, ..lp };
        let mut p = Player::default();
        let mut f = p.play(0.0, 2, 10.0, 9, &bo);
        let mut seen = vec![];
        for i in 1..=6 {
            f = p.tick(0.1 * f64::from(i) + 1e-6, f, 10.0, 9, &bo);
            seen.push(f);
        }
        assert_eq!(seen, vec![3, 4, 3, 2, 3, 4]);
        assert!(p.is_playing());
    }

    #[test]
    fn the_jumps_go_to_the_loop_or_the_ends() {
        let off = Loop::default();
        assert_eq!((off.reverse_target(7), off.forward_target(2, 9)), (1, 9));
        let on = Loop { enabled: true, start: Some(3), end: Some(6), mode: LoopMode::Normal };
        assert_eq!((on.reverse_target(5), on.reverse_target(3)), (3, 1));
        assert_eq!((on.forward_target(5, 9), on.forward_target(6, 9)), (6, 9));
        assert_eq!(on.range(4), (3, 4));
        assert_eq!(Loop { enabled: true, start: Some(8), end: Some(2), ..on }.range(9), (2, 8));
    }

    #[test]
    fn far_behind_it_carries_on_from_now() {
        let lp = Loop { enabled: true, ..Loop::default() };
        let mut p = Player::default();
        p.play(0.0, 1, 24.0, 100, &lp);
        let f = p.tick(60.0, 1, 24.0, 100, &lp);
        assert_eq!(f, 2);
        assert!(p.wait(60.0) > 0.0);
    }

    #[test]
    fn a_rate_that_isnt_whole_keeps_its_own_time() {
        // 29.97 frames a second: frame 301 comes 10.01 s in, not 10 s
        let lp = Loop { enabled: false, ..Loop::default() };
        let rate = 30_000.0 / 1001.0;
        let mut p = Player::default();
        let mut f = p.play(0.0, 1, rate, 1000, &lp);
        let mut now = 0.0;
        while f < 301 {
            now += 0.001;
            f = p.tick(now, f, rate, 1000, &lp);
        }
        assert!((now - 10.01).abs() < 0.0015, "{now}");
        assert!((frame_time(rate) - 1001.0 / 30_000.0).abs() < 1e-12);
        assert_eq!((frame_time(0.0), frame_time(f64::NAN)), (1.0, 1.0));
    }

    /// While sound plays the frame shown is the one the sound heard belongs to: frames passed
    /// while a drawing was slow are left out, and a frame the sound hasn't reached is held.
    #[test]
    fn with_sound_the_frame_is_the_one_heard() {
        let lp = Loop::default();
        let mut p = Player::default();
        assert_eq!(p.play(0.0, 1, 24.0, 100, &lp), 1);
        // half a second heard: frame 13 (12 frames on), however few ticks came
        assert_eq!(p.tick_heard(0.6, 1, 24.0, 100, &lp, Some(0.5)), 13);
        assert_eq!(p.steps(), 12);
        // the sound behind the picture: held
        assert_eq!(p.tick_heard(0.7, 13, 24.0, 100, &lp, Some(0.49)), 13);
        // and on with it; the next frame due when the sound reaches it
        assert_eq!(p.tick_heard(0.8, 13, 24.0, 100, &lp, Some(0.55)), 14);
        assert!((p.wait(0.8) - (14.0 / 24.0 - 0.55)).abs() < 1e-9);
        // past the end: stopped on the last frame
        assert_eq!(p.tick_heard(0.9, 14, 24.0, 100, &lp, Some(30.0)), 100);
        assert!(!p.is_playing());
    }

    /// Heard far on at once, playback lands where stepping frame by frame would have, round,
    /// back and forth, or stopped.
    #[test]
    fn heard_far_on_playback_lands_where_stepping_would() {
        for mode in [LoopMode::Normal, LoopMode::Boomerang] {
            for enabled in [true, false] {
                let lp = Loop { enabled, start: Some(3), end: Some(9), mode };
                for n in [0u64, 1, 5, 6, 7, 12, 13, 14, 25, 100, 1001] {
                    let (mut a, mut b) = (Player::default(), Player::default());
                    let mut fa = a.play(0.0, 4, 10.0, 20, &lp);
                    let mut fb = b.play(0.0, 4, 10.0, 20, &lp);
                    for k in 1..=n + 1 {
                        fa = a.tick(k as f64 * 0.1 + 1e-9, fa, 10.0, 20, &lp);
                        if k == n {
                            fb = b.tick_heard(1.0, fb, 10.0, 20, &lp, Some(n as f64 * 0.1));
                            assert_eq!((fa, a.is_playing()), (fb, b.is_playing()), "{mode:?} {enabled} {n}");
                        }
                    }
                    // and on from there alike
                    fb = b.tick_heard(1.1, fb, 10.0, 20, &lp, Some((n + 1) as f64 * 0.1));
                    assert_eq!((fa, a.is_playing()), (fb, b.is_playing()), "{mode:?} {enabled} {n} then 1");
                }
            }
        }
    }

    /// A move while playing (the frame set by hand, or what playback runs over changed) starts a
    /// new run there, its sound counted from it.
    #[test]
    fn a_move_while_playing_starts_a_new_run_there() {
        let lp = Loop::default();
        let mut p = Player::default();
        p.play(0.0, 1, 24.0, 100, &lp);
        let run = p.run();
        p.tick_heard(0.5, 1, 24.0, 100, &lp, Some(0.5));
        p.moved(0.5, 50, 24.0);
        assert_eq!((p.run(), p.steps(), p.shown()), (run + 1, 0, 50));
        assert_eq!(p.tick_heard(0.6, 50, 24.0, 100, &lp, Some(0.1)), 52);
        // paused: nothing to move
        p.pause();
        p.moved(0.7, 10, 24.0);
        assert_eq!(p.run(), run + 1);
    }

    /// Frames that take three times their time to draw: every frame shown, one a tick, playback
    /// running at a third of its rate; quick ones after get back to time, while not too far behind.
    #[test]
    fn slow_frames_slow_playback_and_none_is_left_out() {
        let lp = Loop { enabled: true, ..Loop::default() };
        let (fps, len) = (24.0, 48);
        let dt = frame_time(fps);
        let mut p = Player::default();
        let mut f = p.play(0.0, 1, fps, len, &lp);
        let (mut now, mut shown) = (0.0, vec![f]);
        for _ in 0..12 {
            // each frame takes 3 frame times to draw, then the next tick comes
            now += 3.0 * dt;
            f = p.tick(now, f, fps, len, &lp);
            shown.push(f);
        }
        assert_eq!(shown, (1..=13).collect::<Vec<u32>>(), "every frame, in order");
        let rate = 12.0 / now;
        println!("drawn at 1/3 of the frame time: {rate:.1} frames a second of 24");
        assert!((rate - 8.0).abs() < 0.01);
        // far behind by now (1.5 s): the clock started again rather than racing
        assert!(now - p.due < MOST_BEHIND);
        // quick frames again: due at the clip's rate, one a tick
        let before = f;
        for _ in 0..4 {
            now += dt * 0.25;
            f = p.tick(now, f, fps, len, &lp);
        }
        assert!(f - before <= 4);
    }
}
