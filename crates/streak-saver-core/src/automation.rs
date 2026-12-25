use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;

use crate::messages::MessageDeck;
use crate::models::{
    AppSettings, ChatPriority, FriendConfig, FriendMessageResult, StreakRunResult,
    AUTO_DISABLE_FAILURE_THRESHOLD, RUN_COVER_SLACK_MINUTES,
};

/// Verbatim v2.2.0 TikTok WebView automation script bundled at compile time.
pub const TIKTOK_AUTOMATION_JS: &str = include_str!("../assets/tiktok_automation.js");

/// Verbatim v2.2.0 group-chat diagnostic script bundled at compile time.
pub const DETECT_GROUPS_JS: &str = include_str!("../assets/detect_groups.js");

/// Canonical error message emitted by `tiktok_automation.js` when a chat is not found.
pub const ERR_USER_NOT_FOUND: &str = "User not found in chat list";

/// Target CSS viewport dimensions so TikTok's virtualized chat list renders lazy children.
pub const TARGET_CSS_WIDTH: u32 = 1920;
pub const TARGET_CSS_HEIGHT: u32 = 1080;

/// Density-scaled physical pixel dimensions for the headless Android WebView.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub struct ViewportSize {
    pub width_px: u32,
    pub height_px: u32,
}

/// Computes physical pixel dimensions for a 1920×1080 CSS viewport at the device's display density.
pub fn compute_webview_viewport(density: f32) -> ViewportSize {
    let clamped = if density.is_finite() && density > 0.5 {
        density.clamp(0.75, 4.0)
    } else {
        1.0
    };
    ViewportSize {
        width_px: ((TARGET_CSS_WIDTH as f32) * clamped).round() as u32,
        height_px: ((TARGET_CSS_HEIGHT as f32) * clamped).round() as u32,
    }
}

/// Escapes a string for safe interpolation inside single-quoted JS literals (`'...'`)
/// in `tiktok_automation.js`, preserving exact v2.2.0 behavior (`\`, `'`, `"`, `\n`, `\r`).
pub fn escape_js_literal(input: &str) -> String {
    let mut out = String::with_capacity(input.len() + 8);
    for ch in input.chars() {
        match ch {
            '\\' => out.push_str("\\\\"),
            '\'' => out.push_str("\\'"),
            '"' => out.push_str("\\\""),
            '\n' => out.push_str("\\n"),
            '\r' => {}
            _ => out.push(ch),
        }
    }
    out
}

/// Renders `tiktok_automation.js` with `[UserName]`, `[Message]`, and `[IsGroup]` substituted.
pub fn render_automation_script(username: &str, message: &str, is_group: bool) -> String {
    render_automation_script_for(username, "", message, is_group)
}

/// Renders `tiktok_automation.js` for one chat. `display_name` is the nickname saved at import;
/// the script opens chats showing it first, and still only sends after the @username matches.
///
/// Placeholders are filled in one pass over the template, so a message or nickname that happens to
/// contain text like `[IsGroup]` is never substituted a second time.
pub fn render_automation_script_for(
    username: &str,
    display_name: &str,
    message: &str,
    is_group: bool,
) -> String {
    let safe_user = escape_js_literal(username.trim());
    let safe_display = escape_js_literal(display_name.trim());
    let safe_msg = escape_js_literal(message);
    let is_group_str = if is_group { "true" } else { "false" };
    let placeholders: [(&str, &str); 4] = [
        ("[UserName]", &safe_user),
        ("[DisplayName]", &safe_display),
        ("[Message]", &safe_msg),
        ("[IsGroup]", is_group_str),
    ];

    let template = TIKTOK_AUTOMATION_JS;
    let mut out = String::with_capacity(template.len() + message.len() + 64);
    let mut rest = template;
    while let Some(start) = rest.find('[') {
        out.push_str(&rest[..start]);
        let tail = &rest[start..];
        match placeholders.iter().find(|(key, _)| tail.starts_with(key)) {
            Some((key, value)) => {
                out.push_str(value);
                rest = &tail[key.len()..];
            }
            None => {
                out.push('[');
                rest = &tail[1..];
            }
        }
    }
    out.push_str(rest);
    out
}

/// Configuration for a single automation run.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct AutomationConfig {
    pub max_retries_per_friend: u32,
    pub skip_unreachable_users: bool,
    pub chat_priority: ChatPriority,
    pub randomize_messages: bool,
    pub custom_message: String,
    /// The pool random mode draws from. `None` means the built-in phrases.
    #[serde(default)]
    pub random_messages: Option<Vec<String>>,
}

impl AutomationConfig {
    fn build_deck(&self) -> MessageDeck {
        match &self.random_messages {
            Some(list) => MessageDeck::from_pool(list.clone()),
            None => MessageDeck::from_builtin(),
        }
    }

    fn build_seeded_deck(&self, seed: u64) -> MessageDeck {
        match &self.random_messages {
            Some(list) => MessageDeck::from_pool_seeded(list.clone(), seed),
            None => MessageDeck::from_builtin_seeded(seed),
        }
    }
}

impl From<&AppSettings> for AutomationConfig {
    fn from(s: &AppSettings) -> Self {
        Self {
            max_retries_per_friend: 2,
            skip_unreachable_users: s.skip_unreachable_users,
            chat_priority: s.chat_priority,
            randomize_messages: s.randomize_normal_messages,
            custom_message: s.message_text.clone(),
            random_messages: s.random_messages.clone(),
        }
    }
}

/// Ordered queue of friends to process in a run, plus count of already-sent-today skips.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct RunPlan {
    pub targets: Vec<FriendConfig>,
    pub skipped_already_sent: usize,
    pub is_targeted_retry: bool,
}

/// Builds a prioritized run plan matching `StreakService` v2.2.0:
/// 1. Keeps only enabled friends.
/// 2. If `targeted_ids` is non-empty, filters to those IDs and bypasses the already-sent-today check.
/// 3. Otherwise skips friends already messaged on `now.date_naive()`.
/// 4. Applies `chat_priority` (`Mixed`, `FriendsFirst`, or `GroupsFirst`) stably.
pub fn build_run_plan(
    friends: &[FriendConfig],
    targeted_ids: Option<&[String]>,
    priority: ChatPriority,
    now: DateTime<Utc>,
) -> RunPlan {
    let today = now.date_naive();
    build_run_plan_with(friends, targeted_ids, priority, |f| {
        f.was_sent_on_date(today)
    })
}

/// Like [`build_run_plan`], but a chat is skipped only when the message it already has is enough
/// to carry it to the next regular run (see [`FriendConfig::is_covered_for_next_run`]).
///
/// `next_regular_run` is when the next scheduled run (not an hourly retry) is due and
/// `period_minutes` is the time between regular runs. Skipping a chat is only safe when the next
/// regular run still reaches it before the streak lapses, so the decision depends on the schedule
/// and not only on how long ago the last message was.
pub fn build_run_plan_for_schedule(
    friends: &[FriendConfig],
    targeted_ids: Option<&[String]>,
    priority: ChatPriority,
    now: DateTime<Utc>,
    next_regular_run: DateTime<Utc>,
    period_minutes: i64,
) -> RunPlan {
    build_run_plan_with(friends, targeted_ids, priority, |f| {
        f.is_covered_for_next_run(
            now,
            next_regular_run,
            period_minutes,
            RUN_COVER_SLACK_MINUTES,
        )
    })
}

fn build_run_plan_with(
    friends: &[FriendConfig],
    targeted_ids: Option<&[String]>,
    priority: ChatPriority,
    already_sent: impl Fn(&FriendConfig) -> bool,
) -> RunPlan {
    let is_targeted_retry = targeted_ids.map(|ids| !ids.is_empty()).unwrap_or(false);
    let target_set: HashSet<&str> = targeted_ids
        .unwrap_or(&[])
        .iter()
        .map(String::as_str)
        .collect();

    let mut targets = Vec::new();
    let mut skipped_already_sent = 0usize;

    for friend in friends {
        if !friend.is_enabled {
            continue;
        }
        if is_targeted_retry {
            if target_set.contains(friend.id.as_str()) {
                targets.push(friend.clone());
            }
            continue;
        }
        if already_sent(friend) {
            skipped_already_sent += 1;
            continue;
        }
        targets.push(friend.clone());
    }

    match priority {
        ChatPriority::Mixed => {}
        ChatPriority::FriendsFirst => {
            targets.sort_by_key(|f| f.is_group);
        }
        ChatPriority::GroupsFirst => {
            targets.sort_by_key(|f| !f.is_group);
        }
    }

    RunPlan {
        targets,
        skipped_already_sent,
        is_targeted_retry,
    }
}

/// Next instruction emitted by `RunStateMachine` to the platform WebView driver.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "action", rename_all = "snake_case")]
pub enum AutomationAction {
    /// Inject the rendered JS script into the already-loaded `/messages` WebView.
    InjectScript {
        friend_id: String,
        target_name: String,
        is_group: bool,
        message: String,
        script: String,
        attempt: u32,
        index: usize,
        total: usize,
    },
    /// All friends processed (or stopped due to unreachable user when `skip_unreachable_users == false`).
    Complete {
        summary: String,
        had_errors: bool,
        auto_disabled_ids: Vec<String>,
    },
}

/// Pure Rust state machine driving per-friend injection, bounded retries, unmatched-callback
/// protection, and 3-strike auto-disable logic.
#[derive(Debug)]
pub struct RunStateMachine {
    config: AutomationConfig,
    targets: Vec<FriendConfig>,
    is_targeted_retry: bool,
    started_at: DateTime<Utc>,
    cursor: usize,
    current_attempt: u32,
    deck: MessageDeck,
    /// The message picked for the chat at `cursor`. Retries of that chat send the same text, so a
    /// retry can never put a second random phrase next to the first one.
    current_message: Option<String>,
    results: Vec<FriendMessageResult>,
    auto_disabled_ids: Vec<String>,
}

impl RunStateMachine {
    pub fn new(plan: RunPlan, config: AutomationConfig, started_at: DateTime<Utc>) -> Self {
        let deck = config.build_deck();
        Self {
            config,
            targets: plan.targets,
            is_targeted_retry: plan.is_targeted_retry,
            started_at,
            cursor: 0,
            current_attempt: 1,
            deck,
            current_message: None,
            results: Vec::new(),
            auto_disabled_ids: Vec::new(),
        }
    }

    pub fn with_seeded_deck(mut self, seed: u64) -> Self {
        self.deck = self.config.build_seeded_deck(seed);
        self
    }

    /// IDs of chats switched off so far in this run (three "not found" failures in a row).
    pub fn auto_disabled_ids(&self) -> &[String] {
        &self.auto_disabled_ids
    }

    /// Emits the next action for the current cursor position.
    pub fn next_action(&mut self) -> AutomationAction {
        let total = self.targets.len();
        let Some(friend) = self.targets.get(self.cursor).cloned() else {
            return self.build_complete_action();
        };

        let message = match &self.current_message {
            Some(picked) => picked.clone(),
            None => {
                let picked = if self.config.randomize_messages {
                    self.deck
                        .next_message()
                        .map(ToString::to_string)
                        .unwrap_or_else(|| self.config.custom_message.clone())
                } else {
                    self.config.custom_message.clone()
                };
                self.current_message = Some(picked.clone());
                picked
            }
        };

        let script = render_automation_script_for(
            &friend.username,
            &friend.display_name,
            &message,
            friend.is_group,
        );
        AutomationAction::InjectScript {
            friend_id: friend.id,
            target_name: friend.username,
            is_group: friend.is_group,
            message,
            script,
            attempt: self.current_attempt,
            index: self.cursor + 1,
            total,
        }
    }

    /// Handles the `StreakApp.onMessageSent(userName, success, errorMessage)` callback
    /// and updates the corresponding `FriendConfig` counters in `all_friends`.
    pub fn handle_callback(
        &mut self,
        callback_user: &str,
        success: bool,
        error_message: &str,
        now: DateTime<Utc>,
        all_friends: &mut [FriendConfig],
    ) -> AutomationAction {
        let Some(current) = self.targets.get(self.cursor).cloned() else {
            return self.build_complete_action();
        };

        // Guard against stale or mismatched JS callback targets (bounded per-friend retry).
        let normalized_cb = callback_user.trim().trim_start_matches('@');
        let normalized_cur = current.username.trim().trim_start_matches('@');
        if !normalized_cb.eq_ignore_ascii_case(normalized_cur) {
            if self.current_attempt <= self.config.max_retries_per_friend {
                self.current_attempt += 1;
                return self.next_action();
            }
            // Retry budget exhausted on unmatched callback target.
            self.record_failure(
                &current,
                "Max retries exceeded for unmatched callback target",
                now,
                all_friends,
            );
            self.advance_cursor();
            return self.next_action();
        }

        if success {
            if let Some(f) = all_friends.iter_mut().find(|f| f.id == current.id) {
                f.last_message_sent = Some(now);
                f.success_count = f.success_count.saturating_add(1);
                f.consecutive_failures = 0;
            }
            self.results.push(FriendMessageResult {
                friend_id: current.id,
                username: current.username,
                display_name: current.display_name,
                is_group: current.is_group,
                failed: false,
                error_message: None,
                timestamp: now,
            });
            self.advance_cursor();
            return self.next_action();
        }

        // Failure path: retry up to `max_retries_per_friend` before recording final failure.
        // "Not found" comes from a scan of the whole chat list (twice), so one fresh-page retry is
        // enough; two more full scans only burned the run's time and starved the chats after it.
        let retry_budget = if error_message.contains(ERR_USER_NOT_FOUND) {
            self.config.max_retries_per_friend.min(1)
        } else {
            self.config.max_retries_per_friend
        };
        if self.current_attempt <= retry_budget {
            self.current_attempt += 1;
            return self.next_action();
        }

        self.record_failure(&current, error_message, now, all_friends);

        if !self.config.skip_unreachable_users {
            // The run ends here; the chats after this one are listed, not left out silently.
            self.advance_cursor();
            self.skip_remaining(
                "the run stopped at the first failed chat (\"Skip chats that can't be found\" is off)",
                false,
                now,
            );
            return self.build_complete_action();
        }

        self.advance_cursor();
        self.next_action()
    }

    /// Records every chat the run did not get to, so a run cut short (time limit, stop, TikTok
    /// failing to load) shows them in the history instead of leaving them out silently. Friend
    /// counters are not touched. `in_flight` says the current chat's script was still working when
    /// the run ended (its message may or may not have gone out). Returns how many were recorded.
    pub fn skip_remaining(&mut self, reason: &str, in_flight: bool, now: DateTime<Utc>) -> usize {
        let reason = reason.trim();
        let reason = if reason.is_empty() {
            "run ended"
        } else {
            reason
        };
        let mut recorded = 0;
        while let Some(current) = self.targets.get(self.cursor).cloned() {
            let error = if recorded == 0 && in_flight {
                format!("Run ended during this chat: {reason}")
            } else {
                format!("Not attempted: {reason}")
            };
            self.results.push(FriendMessageResult {
                friend_id: current.id.clone(),
                username: current.username.clone(),
                display_name: current.display_name.clone(),
                is_group: current.is_group,
                failed: true,
                error_message: Some(error),
                timestamp: now,
            });
            recorded += 1;
            self.advance_cursor();
        }
        recorded
    }

    /// Consumes the state machine and builds the final `StreakRunResult` for `run_history`.
    pub fn finish(self, finished_at: DateTime<Utc>) -> StreakRunResult {
        let duration_ms = (finished_at - self.started_at).num_milliseconds().max(0) as u64;
        StreakRunResult {
            run_time: self.started_at,
            duration_ms,
            is_targeted_retry: self.is_targeted_retry,
            friends_error_message: None,
            friend_results: self.results,
        }
    }

    fn record_failure(
        &mut self,
        current: &FriendConfig,
        error_message: &str,
        now: DateTime<Utc>,
        all_friends: &mut [FriendConfig],
    ) {
        let clean_err = if error_message.trim().is_empty() {
            "Unknown send error"
        } else {
            error_message.trim()
        };

        if let Some(f) = all_friends.iter_mut().find(|f| f.id == current.id) {
            f.failure_count = f.failure_count.saturating_add(1);
            f.consecutive_failures = f.consecutive_failures.saturating_add(1);
            // Auto-disable missing friend only after 3 consecutive failed runs (RusdiEneri cca1651 / v2.2.0).
            if clean_err.contains(ERR_USER_NOT_FOUND)
                && f.consecutive_failures >= AUTO_DISABLE_FAILURE_THRESHOLD
            {
                f.is_enabled = false;
                self.auto_disabled_ids.push(f.id.clone());
            }
        }

        self.results.push(FriendMessageResult {
            friend_id: current.id.clone(),
            username: current.username.clone(),
            display_name: current.display_name.clone(),
            is_group: current.is_group,
            failed: true,
            error_message: Some(clean_err.to_string()),
            timestamp: now,
        });
    }

    fn advance_cursor(&mut self) {
        self.cursor += 1;
        self.current_attempt = 1;
        self.current_message = None;
    }

    fn build_complete_action(&self) -> AutomationAction {
        let sent = self.results.iter().filter(|r| !r.failed).count();
        let failed = self.results.iter().filter(|r| r.failed).count();
        let summary = format!("Done: {sent} sent, {failed} failed");
        AutomationAction::Complete {
            summary,
            had_errors: failed > 0,
            auto_disabled_ids: self.auto_disabled_ids.clone(),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::TimeZone;

    fn ts(h: u32) -> DateTime<Utc> {
        Utc.with_ymd_and_hms(2026, 11, 21, h, 0, 0)
            .single()
            .unwrap_or_else(Utc::now)
    }

    #[test]
    fn js_escaping_matches_v2_2_0() {
        assert_eq!(
            escape_js_literal("Hi 'Bob' \"\\\"\nNext"),
            "Hi \\'Bob\\' \\\"\\\\\\\"\\nNext"
        );
    }

    #[test]
    fn priority_orders_friends_and_groups() {
        let friends = vec![
            FriendConfig::new_group("g1", "Squad"),
            FriendConfig::new_friend("f1", "@alice", "Alice"),
            FriendConfig::new_group("g2", "Family"),
            FriendConfig::new_friend("f2", "bob", "Bob"),
        ];
        let plan = build_run_plan(&friends, None, ChatPriority::FriendsFirst, ts(10));
        let ids: Vec<&str> = plan.targets.iter().map(|f| f.id.as_str()).collect();
        assert_eq!(ids, vec!["f1", "f2", "g1", "g2"]);

        let plan_g = build_run_plan(&friends, None, ChatPriority::GroupsFirst, ts(10));
        let ids_g: Vec<&str> = plan_g.targets.iter().map(|f| f.id.as_str()).collect();
        assert_eq!(ids_g, vec!["g1", "g2", "f1", "f2"]);
    }

    fn plan_at(
        friend: &FriendConfig,
        now: DateTime<Utc>,
        next_regular: DateTime<Utc>,
        period_minutes: i64,
    ) -> RunPlan {
        build_run_plan_for_schedule(
            std::slice::from_ref(friend),
            None,
            ChatPriority::Mixed,
            now,
            next_regular,
            period_minutes,
        )
    }

    fn sent_at(t: DateTime<Utc>) -> FriendConfig {
        let mut f = FriendConfig::new_friend("f1", "alice", "Alice");
        f.last_message_sent = Some(t);
        f
    }

    const DAY: i64 = 24 * 60;
    const H23: i64 = 23 * 60;

    #[test]
    fn a_chat_with_no_message_yet_is_always_planned() {
        let f = FriendConfig::new_friend("f1", "alice", "Alice");
        let now = ts(10);
        assert_eq!(
            plan_at(&f, now, now + chrono::Duration::hours(23), H23)
                .targets
                .len(),
            1
        );
    }

    #[test]
    fn the_regular_run_never_skips_a_chat_that_was_sent_hours_earlier() {
        // The ambonzeze case: a fixed 03:30 run, the chat was messaged by hand at 17:09 the day
        // before. 10 hours is "recent", but the next regular run is 24 hours away, so skipping now
        // would leave the chat 34 hours without a message.
        let slot = ts(3);
        let sent = slot - chrono::Duration::hours(10);
        let plan = plan_at(&sent_at(sent), slot, slot + chrono::Duration::days(1), DAY);
        assert_eq!(plan.targets.len(), 1);
        assert_eq!(plan.skipped_already_sent, 0);
    }

    #[test]
    fn a_manual_run_sends_to_a_chat_that_would_otherwise_miss_the_next_slot() {
        // Fixed 03:30 schedule, manual "Run now" at 06:05 the next morning. The chat was last
        // sent at 17:09 the day before, so the next slot (21 h away) would be 34 h after it.
        let slot_next = ts(3) + chrono::Duration::days(1);
        let manual = ts(3) + chrono::Duration::minutes(2 * 60 + 35);
        let sent = ts(3) - chrono::Duration::minutes(10 * 60 + 21);
        let plan = plan_at(&sent_at(sent), manual, slot_next, DAY);
        assert_eq!(plan.targets.len(), 1);
    }

    #[test]
    fn a_manual_run_after_the_slot_skips_chats_the_slot_already_sent() {
        let slot = ts(3);
        let slot_next = slot + chrono::Duration::days(1);
        let manual = slot + chrono::Duration::hours(3);
        let sent = slot + chrono::Duration::minutes(7);
        let plan = plan_at(&sent_at(sent), manual, slot_next, DAY);
        assert!(plan.targets.is_empty());
        assert_eq!(plan.skipped_already_sent, 1);
    }

    #[test]
    fn hourly_retries_skip_chats_the_slot_run_sent_in_interval_mode() {
        // 23 h rhythm: slot at 06:00, the chat went out at 06:12, a retry runs at 07:20.
        let slot = ts(6);
        let next_regular = slot + chrono::Duration::hours(23);
        let retry = slot + chrono::Duration::minutes(80);
        let sent = slot + chrono::Duration::minutes(12);
        assert!(plan_at(&sent_at(sent), retry, next_regular, H23)
            .targets
            .is_empty());
    }

    #[test]
    fn a_chat_sent_on_a_late_retry_is_planned_at_the_next_slot() {
        // The chat only got through on the 3rd hourly retry, 3 h 25 min after the slot.
        let slot = ts(6);
        let sent = slot + chrono::Duration::minutes(3 * 60 + 25);
        let next_slot = slot + chrono::Duration::hours(23);
        let plan = plan_at(
            &sent_at(sent),
            next_slot,
            next_slot + chrono::Duration::hours(23),
            H23,
        );
        assert_eq!(plan.targets.len(), 1);
    }

    #[test]
    fn a_manual_run_just_before_the_slot_does_not_make_the_slot_skip() {
        // Slot at 06:00, manual run at 05:00 sends to a chat that is due. The slot run must not
        // treat that send as covering the following day.
        let slot = ts(6);
        let manual = slot - chrono::Duration::hours(1);
        let sent = manual + chrono::Duration::minutes(1);
        let at_slot = plan_at(
            &sent_at(sent),
            slot,
            slot + chrono::Duration::hours(23),
            H23,
        );
        assert_eq!(at_slot.targets.len(), 1);
    }

    #[test]
    fn nobody_is_ever_left_longer_than_the_period_plus_slack() {
        // Simulate a day of mixed manual runs against a 23 h interval schedule and check the
        // longest gap any chat goes without a message.
        let period = chrono::Duration::hours(23);
        let first_slot = ts(6);
        for manual_offset_min in (0..(23 * 60)).step_by(7) {
            let mut last = first_slot - chrono::Duration::hours(1);
            let mut longest = chrono::Duration::zero();
            let manual = first_slot + chrono::Duration::minutes(manual_offset_min);
            let mut runs: Vec<(DateTime<Utc>, DateTime<Utc>)> = vec![];
            for k in 0..6 {
                let slot = first_slot + period * k;
                runs.push((slot, slot + period));
                if k == 1 {
                    // a manual run somewhere between slot 1 and slot 2
                    runs.push((manual + period, slot + period));
                }
            }
            runs.sort();
            for (now, next_regular) in runs {
                let f = sent_at(last);
                if !plan_at(&f, now, next_regular, H23).targets.is_empty() {
                    longest = longest.max(now - last);
                    last = now;
                }
            }
            assert!(
                longest <= period + chrono::Duration::minutes(RUN_COVER_SLACK_MINUTES),
                "gap of {longest} with a manual run at +{manual_offset_min} min"
            );
        }
    }

    #[test]
    fn a_timestamp_in_the_future_never_blocks_sending() {
        let now = ts(10);
        let f = sent_at(now + chrono::Duration::hours(5));
        assert_eq!(
            plan_at(&f, now, now + chrono::Duration::hours(23), H23)
                .targets
                .len(),
            1
        );
    }

    #[test]
    fn hourly_interval_does_not_skip_every_other_run() {
        let f = sent_at(ts(6) + chrono::Duration::minutes(2));
        // 1 h rhythm: at 07:00 the next regular run is 08:00.
        let plan = plan_at(&f, ts(7), ts(8), 60);
        assert_eq!(plan.targets.len(), 1);
    }

    #[test]
    fn stopping_at_the_first_failure_lists_the_chats_not_reached() {
        let mut friends = vec![
            FriendConfig::new_friend("f1", "ghost", "Ghost"),
            FriendConfig::new_friend("f2", "second", "Second"),
        ];
        let plan = build_run_plan(&friends, None, ChatPriority::Mixed, ts(10));
        let config = AutomationConfig {
            skip_unreachable_users: false,
            ..plain_config(0)
        };
        let mut sm = RunStateMachine::new(plan, config, ts(10));
        let _ = sm.next_action();
        let done = sm.handle_callback("ghost", false, ERR_USER_NOT_FOUND, ts(10), &mut friends);
        assert!(matches!(done, AutomationAction::Complete { .. }));
        let result = sm.finish(ts(11));
        assert_eq!(result.friend_results.len(), 2);
        assert_eq!(result.friend_results[1].username, "second");
        assert!(result.friend_results[1]
            .error_message
            .as_deref()
            .unwrap_or_default()
            .starts_with("Not attempted:"));
        assert!(friends[1].is_enabled);
        assert_eq!(friends[1].consecutive_failures, 0);
    }

    #[test]
    fn auto_disables_friend_only_on_third_consecutive_not_found() {
        let mut friends = vec![FriendConfig {
            consecutive_failures: 2,
            ..FriendConfig::new_friend("f1", "ghost", "Ghost")
        }];
        let plan = build_run_plan(&friends, None, ChatPriority::Mixed, ts(10));
        let config = AutomationConfig {
            max_retries_per_friend: 0,
            skip_unreachable_users: true,
            chat_priority: ChatPriority::Mixed,
            randomize_messages: false,
            custom_message: "streak".to_string(),
            random_messages: None,
        };
        let mut sm = RunStateMachine::new(plan, config, ts(10));
        let _ = sm.next_action();
        let done = sm.handle_callback("ghost", false, ERR_USER_NOT_FOUND, ts(10), &mut friends);
        assert!(matches!(
            done,
            AutomationAction::Complete {
                had_errors: true,
                ..
            }
        ));
        assert!(!friends[0].is_enabled);
        assert_eq!(friends[0].consecutive_failures, 3);
    }

    fn plain_config(max_retries: u32) -> AutomationConfig {
        AutomationConfig {
            max_retries_per_friend: max_retries,
            skip_unreachable_users: true,
            chat_priority: ChatPriority::Mixed,
            randomize_messages: false,
            custom_message: "streak".to_string(),
            random_messages: None,
        }
    }

    fn inject_target(action: &AutomationAction) -> Option<(String, u32)> {
        match action {
            AutomationAction::InjectScript {
                target_name,
                attempt,
                ..
            } => Some((target_name.clone(), *attempt)),
            _ => None,
        }
    }

    #[test]
    fn not_found_is_retried_once_other_errors_use_the_full_budget() {
        let mut friends = vec![
            FriendConfig::new_friend("f1", "aaron", "Aaron"),
            FriendConfig::new_friend("f2", "dea", "Dea"),
        ];
        let plan = build_run_plan(&friends, None, ChatPriority::Mixed, ts(10));
        let mut sm = RunStateMachine::new(plan, plain_config(2), ts(10));
        let first = sm.next_action();
        let first_target = inject_target(&first);
        assert!(first_target.is_some());
        let (who, _) = first_target.unwrap_or_default();
        let other = if who == "aaron" { "dea" } else { "aaron" };

        let not_found = format!("{ERR_USER_NOT_FOUND} (checked 40 chats, end of list)");
        let retry = sm.handle_callback(&who, false, &not_found, ts(10), &mut friends);
        assert_eq!(inject_target(&retry), Some((who.clone(), 2)));
        // Second "not found": recorded, move on to the next chat instead of a third scan.
        let next = sm.handle_callback(&who, false, &not_found, ts(10), &mut friends);
        assert_eq!(inject_target(&next), Some((other.to_string(), 1)));

        // Any other error still gets two retries.
        let a2 = sm.handle_callback(
            other,
            false,
            "Message input not found",
            ts(10),
            &mut friends,
        );
        assert_eq!(inject_target(&a2), Some((other.to_string(), 2)));
        let a3 = sm.handle_callback(
            other,
            false,
            "Message input not found",
            ts(10),
            &mut friends,
        );
        assert_eq!(inject_target(&a3), Some((other.to_string(), 3)));
    }

    #[test]
    fn a_cut_short_run_lists_the_chats_it_did_not_reach() {
        let mut friends = vec![
            FriendConfig::new_friend("f1", "a", "A"),
            FriendConfig::new_friend("f2", "b", "B"),
            FriendConfig::new_friend("f3", "c", "C"),
        ];
        let plan = build_run_plan(&friends, None, ChatPriority::Mixed, ts(10));
        let mut sm = RunStateMachine::new(plan, plain_config(0), ts(10));
        let first = sm.next_action();
        let first_target = inject_target(&first);
        assert!(first_target.is_some());
        let (who, _) = first_target.unwrap_or_default();
        let _ = sm.handle_callback(&who, true, "", ts(10), &mut friends);

        let skipped = sm.skip_remaining("Stopped after 40 minutes.", true, ts(11));
        assert_eq!(skipped, 2);
        let result = sm.finish(ts(11));
        assert_eq!(result.friend_results.len(), 3);
        assert_eq!(result.sent_count(), 1);
        assert_eq!(result.failed_count(), 2);
        let errors: Vec<String> = result
            .friend_results
            .iter()
            .filter_map(|r| r.error_message.clone())
            .collect();
        assert_eq!(
            errors,
            vec![
                "Run ended during this chat: Stopped after 40 minutes.".to_string(),
                "Not attempted: Stopped after 40 minutes.".to_string(),
            ]
        );
        // Never-tried chats do not count toward the three-strikes auto-disable.
        assert!(friends
            .iter()
            .all(|f| f.consecutive_failures == 0 && f.is_enabled));
    }

    #[test]
    fn skip_remaining_between_chats_marks_none_as_in_flight() {
        let friends = vec![FriendConfig::new_friend("f1", "a", "A")];
        let plan = build_run_plan(&friends, None, ChatPriority::Mixed, ts(10));
        let mut sm = RunStateMachine::new(plan, plain_config(0), ts(10));
        let _ = sm.next_action();
        assert_eq!(sm.skip_remaining("", false, ts(10)), 1);
        let result = sm.finish(ts(10));
        assert_eq!(
            result.friend_results[0].error_message.as_deref(),
            Some("Not attempted: run ended")
        );
    }

    #[test]
    fn script_gets_the_display_name_and_placeholders_are_filled_once() {
        let js =
            render_automation_script_for("aaron.fa", "Aaron [IsGroup] 🔥", "hi [UserName]", false);
        assert!(js.contains("var userName = 'aaron.fa';"));
        assert!(js.contains("var displayName = 'Aaron [IsGroup] 🔥';"));
        assert!(js.contains("var message = 'hi [UserName]';"));
        assert!(js.contains("var isGroup = 'false' === 'true';"));
        // The guard for an unrendered template must survive rendering untouched.
        assert!(js.contains("'[Display' + 'Name]'"));
        // The old three-argument form leaves the display name empty.
        let legacy = render_automation_script("dea", "streak", true);
        assert!(legacy.contains("var displayName = '';"));
        assert!(legacy.contains("var isGroup = 'true' === 'true';"));
    }

    #[test]
    fn viewport_density_scaling() {
        let vp = compute_webview_viewport(2.75);
        assert_eq!(vp.width_px, 5280);
        assert_eq!(vp.height_px, 2970);
    }

    fn random_config(pool: Option<Vec<String>>) -> AutomationConfig {
        AutomationConfig {
            max_retries_per_friend: 0,
            skip_unreachable_users: true,
            chat_priority: ChatPriority::Mixed,
            randomize_messages: true,
            custom_message: "my own text".to_string(),
            random_messages: pool,
        }
    }

    fn first_message(config: AutomationConfig, seed: u64) -> String {
        let friends = vec![FriendConfig::new_friend("f1", "alice", "Alice")];
        let plan = build_run_plan(&friends, None, ChatPriority::Mixed, ts(10));
        let mut sm = RunStateMachine::new(plan, config, ts(10)).with_seeded_deck(seed);
        match sm.next_action() {
            AutomationAction::InjectScript { message, .. } => message,
            AutomationAction::Complete { .. } => String::new(),
        }
    }

    #[test]
    fn random_mode_draws_from_the_users_pool() {
        let pool = vec!["only this".to_string()];
        assert_eq!(first_message(random_config(Some(pool)), 3), "only this");
    }

    #[test]
    fn random_mode_with_an_emptied_pool_sends_the_custom_message() {
        assert_eq!(
            first_message(random_config(Some(Vec::new())), 3),
            "my own text"
        );
    }

    #[test]
    fn random_mode_without_a_pool_uses_the_built_in_phrases() {
        let msg = first_message(random_config(None), 3);
        assert!(crate::messages::RANDOMIZED_STREAK_MESSAGES.contains(&msg.as_str()));
    }

    fn inject_message(action: &AutomationAction) -> Option<String> {
        match action {
            AutomationAction::InjectScript { message, .. } => Some(message.clone()),
            AutomationAction::Complete { .. } => None,
        }
    }

    #[test]
    fn retries_of_one_chat_send_the_same_random_message() {
        let mut friends = vec![
            FriendConfig::new_friend("f1", "alice", "Alice"),
            FriendConfig::new_friend("f2", "bob", "Bob"),
        ];
        let plan = build_run_plan(&friends, None, ChatPriority::Mixed, ts(10));
        let pool: Vec<String> = (0..50).map(|i| format!("api {i}")).collect();
        let config = AutomationConfig {
            max_retries_per_friend: 2,
            ..random_config(Some(pool))
        };
        let mut sm = RunStateMachine::new(plan, config, ts(10)).with_seeded_deck(7);
        let first = inject_message(&sm.next_action());
        let retry1 = sm.handle_callback("alice", false, "Timed out", ts(10), &mut friends);
        let retry2 = sm.handle_callback("alice", false, "Timed out", ts(10), &mut friends);
        assert_eq!(inject_message(&retry1), first);
        assert_eq!(inject_message(&retry2), first);
        // The next chat gets a fresh pick.
        let next = sm.handle_callback("alice", false, "Timed out", ts(10), &mut friends);
        assert!(
            matches!(next, AutomationAction::InjectScript { ref target_name, .. } if target_name == "bob")
        );
        assert_ne!(inject_message(&next), None);
    }

    #[test]
    fn a_successful_chat_does_not_reuse_its_message_for_the_next_one() {
        let mut friends = vec![
            FriendConfig::new_friend("f1", "alice", "Alice"),
            FriendConfig::new_friend("f2", "bob", "Bob"),
        ];
        let plan = build_run_plan(&friends, None, ChatPriority::Mixed, ts(10));
        let pool: Vec<String> = (0..50).map(|i| format!("api {i}")).collect();
        let mut sm =
            RunStateMachine::new(plan, random_config(Some(pool)), ts(10)).with_seeded_deck(7);
        let first = inject_message(&sm.next_action());
        let second = inject_message(&sm.handle_callback("alice", true, "", ts(10), &mut friends));
        assert!(first.is_some() && second.is_some());
        assert_ne!(first, second);
    }

    #[test]
    fn config_from_settings_carries_the_pool() {
        let settings = AppSettings {
            randomize_normal_messages: true,
            random_messages: Some(vec!["a".to_string()]),
            ..AppSettings::default()
        };
        let config = AutomationConfig::from(&settings);
        assert!(config.randomize_messages);
        assert_eq!(config.random_messages, Some(vec!["a".to_string()]));
    }

    #[test]
    fn old_config_json_without_a_pool_still_loads() {
        let raw = r#"{"max_retries_per_friend":2,"skip_unreachable_users":true,
            "chat_priority":"mixed","randomize_messages":true,"custom_message":"x"}"#;
        let config: Option<AutomationConfig> = serde_json::from_str(raw).ok();
        assert_eq!(config.map(|c| c.random_messages), Some(None));
    }
}
