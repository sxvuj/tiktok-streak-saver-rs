use chrono::{DateTime, Duration, NaiveDate, Utc};
use serde::{Deserialize, Serialize};

use crate::messages::{builtin_messages, RANDOMIZED_STREAK_MESSAGES};

/// Default custom streak message matching `Jon2G/TiktokStreakSaver` v2.2.0.
pub const DEFAULT_MESSAGE_TEXT: &str = "Hey! Keeping our streak alive! 🔥";

/// Default run interval in hours (classic 23-hour streak window).
pub const DEFAULT_INTERVAL_HOURS: u8 = 23;

/// Maximum number of run history entries persisted on device.
pub const MAX_RUN_HISTORY: usize = 50;

/// How long before a regular run a message still counts as the message for that run, in minutes.
///
/// A run that finds a chat already messaged within this slack of the *next* regular run's
/// reach skips it; anything older is sent again. See [`FriendConfig::is_covered_for_next_run`].
pub const RUN_COVER_SLACK_MINUTES: i64 = 30;

/// Consecutive "User not found in chat list" failures before auto-disabling a friend.
pub const AUTO_DISABLE_FAILURE_THRESHOLD: u32 = 3;

/// Chat ordering priority when processing both DMs and group chats.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum ChatPriority {
    #[default]
    Mixed,
    FriendsFirst,
    GroupsFirst,
}

impl ChatPriority {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Mixed => "mixed",
            Self::FriendsFirst => "friends_first",
            Self::GroupsFirst => "groups_first",
        }
    }

    pub fn from_setting(value: &str) -> Self {
        match value.trim().to_ascii_lowercase().as_str() {
            "friends_first" => Self::FriendsFirst,
            "groups_first" => Self::GroupsFirst,
            _ => Self::Mixed,
        }
    }
}

/// Configuration and lifetime counters for a single TikTok friend or group chat.
/// Field names preserve JSON compatibility with `TiktokStreakSaver` v2.2.0 (`PascalCase`).
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "PascalCase")]
pub struct FriendConfig {
    pub id: String,
    pub username: String,
    #[serde(default)]
    pub display_name: String,
    #[serde(default = "default_true")]
    pub is_enabled: bool,
    #[serde(default)]
    pub last_message_sent: Option<DateTime<Utc>>,
    #[serde(default)]
    pub success_count: u32,
    #[serde(default)]
    pub failure_count: u32,
    #[serde(default)]
    pub consecutive_failures: u32,
    #[serde(default)]
    pub is_group: bool,
}

fn default_true() -> bool {
    true
}

impl FriendConfig {
    pub fn new_friend(
        id: impl Into<String>,
        username: impl Into<String>,
        display_name: impl Into<String>,
    ) -> Self {
        Self {
            id: id.into(),
            username: normalize_target_name(&username.into(), false),
            display_name: display_name.into().trim().to_string(),
            is_enabled: true,
            last_message_sent: None,
            success_count: 0,
            failure_count: 0,
            consecutive_failures: 0,
            is_group: false,
        }
    }

    pub fn new_group(id: impl Into<String>, group_name: impl Into<String>) -> Self {
        let name = group_name.into().trim().to_string();
        Self {
            id: id.into(),
            username: name.clone(),
            display_name: name,
            is_enabled: true,
            last_message_sent: None,
            success_count: 0,
            failure_count: 0,
            consecutive_failures: 0,
            is_group: true,
        }
    }

    /// Returns display label used in logs and notifications (`@username` or `Group: name`).
    pub fn display_label(&self) -> String {
        if self.is_group {
            format!("Group: {}", self.username)
        } else {
            format!("@{}", self.username.trim_start_matches('@'))
        }
    }

    /// Returns whether a message was already sent to this friend on the given UTC calendar day.
    pub fn was_sent_on_date(&self, date: NaiveDate) -> bool {
        self.last_message_sent
            .map(|ts| ts.date_naive() == date)
            .unwrap_or(false)
    }

    /// Returns whether the message this chat already has is enough to carry it to the next
    /// regular run, so a run happening now can skip it.
    ///
    /// A chat is covered when its last message is no older than one period (plus `slack_minutes`)
    /// before `next_regular_run`. Equivalently: skipping now is only safe if the next regular run
    /// would still reach the chat inside the streak window. A plain "sent N hours ago" rule cannot
    /// know that and lets a chat that was messaged by hand in the evening be skipped by the
    /// early-morning run, which then leaves it almost 34 hours without a message.
    ///
    /// A timestamp in the future (clock change) never counts as covered, so a wrong clock can
    /// never block sending forever.
    pub fn is_covered_for_next_run(
        &self,
        now: DateTime<Utc>,
        next_regular_run: DateTime<Utc>,
        period_minutes: i64,
        slack_minutes: i64,
    ) -> bool {
        self.last_message_sent
            .map(|sent| {
                sent <= now
                    && sent
                        >= next_regular_run
                            - Duration::minutes(period_minutes)
                            - Duration::minutes(slack_minutes)
            })
            .unwrap_or(false)
    }

    /// For a chat that [`Self::is_covered_for_next_run`] leaves alone: the first regular run that
    /// sends to it again. That is the next one, unless the message is so close to it (within the
    /// slack) that it counts for that run too.
    pub fn next_regular_run_that_sends(
        &self,
        next_regular_run: DateTime<Utc>,
        period_minutes: i64,
        slack_minutes: i64,
    ) -> DateTime<Utc> {
        match self.last_message_sent {
            Some(sent) if sent >= next_regular_run - Duration::minutes(slack_minutes) => {
                next_regular_run + Duration::minutes(period_minutes)
            }
            _ => next_regular_run,
        }
    }
}

/// Normalizes a TikTok username (strips leading `@` and trims) or group name (trims).
pub fn normalize_target_name(raw: &str, is_group: bool) -> String {
    let trimmed = raw.trim();
    if is_group {
        trimmed.to_string()
    } else {
        trimmed.trim_start_matches('@').trim().to_string()
    }
}

/// Per-friend outcome within a streak run.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "PascalCase")]
pub struct FriendMessageResult {
    pub friend_id: String,
    pub username: String,
    #[serde(default)]
    pub display_name: String,
    #[serde(default)]
    pub is_group: bool,
    pub failed: bool,
    #[serde(default)]
    pub error_message: Option<String>,
    pub timestamp: DateTime<Utc>,
}

/// Complete record of a single automated or manual streak run.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "PascalCase")]
pub struct StreakRunResult {
    pub run_time: DateTime<Utc>,
    /// Run duration in milliseconds.
    pub duration_ms: u64,
    #[serde(default)]
    pub is_targeted_retry: bool,
    #[serde(default)]
    pub friends_error_message: Option<String>,
    #[serde(default)]
    pub friend_results: Vec<FriendMessageResult>,
}

impl StreakRunResult {
    pub fn sent_count(&self) -> usize {
        self.friend_results.iter().filter(|r| !r.failed).count()
    }

    pub fn failed_count(&self) -> usize {
        self.friend_results.iter().filter(|r| r.failed).count()
    }

    pub fn total_count(&self) -> usize {
        self.friend_results.len()
    }

    pub fn failed_friend_ids(&self) -> Vec<String> {
        self.friend_results
            .iter()
            .filter(|r| r.failed)
            .map(|r| r.friend_id.clone())
            .collect()
    }

    /// Success rate in `[0.0, 100.0]`. Returns `100.0` if no friends were attempted without error.
    pub fn success_rate_pct(&self) -> f64 {
        let total = self.total_count();
        if total == 0 {
            if self.friends_error_message.is_some() {
                0.0
            } else {
                100.0
            }
        } else {
            (self.sent_count() as f64 / total as f64) * 100.0
        }
    }
}

/// Aggregate statistics computed from persisted `run_history`.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct HistoryStats {
    pub total_runs: usize,
    pub total_messages_sent: usize,
    pub total_messages_failed: usize,
    pub overall_success_rate_pct: f64,
    pub last_run_time: Option<DateTime<Utc>>,
}

/// Result of importing a friends JSON file.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct ImportReport {
    pub added: usize,
    pub skipped_duplicates: usize,
    pub skipped_invalid: usize,
}

/// Summary of a finished (or stopped) streak run.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct RunSummary {
    pub sent: usize,
    pub failed: usize,
    pub total: usize,
    pub had_errors: bool,
    /// Number of chats switched off during this run after repeated "not found" failures.
    pub auto_disabled: usize,
    /// `false` when nothing was attempted, in which case no history entry is written.
    pub recorded: bool,
    pub summary: String,
    /// Set when friend counters could not be written to disk during the run.
    pub warning: Option<String>,
}

/// Numbers shown on the Home screen.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct DashboardState {
    pub total_targets: usize,
    pub enabled_targets: usize,
    pub friends_total: usize,
    pub groups_total: usize,
    /// Enabled chats that received a message on the user's local calendar day.
    pub sent_today: usize,
    pub remaining_today: usize,
    /// Enabled chats a run started now would send to, whether or not they had a message today.
    pub due_now: usize,
    /// Chats counted in `remaining_today` that a run started now leaves alone, because their last
    /// message lasts until the next regular run.
    pub waiting: usize,
    /// When waiting chats are sent to again: the earliest regular run that sends to any of them.
    /// With no schedule at all, the time from which every one of them can be sent.
    pub waiting_run: Option<DateTime<Utc>>,
    /// How many of the waiting chats `waiting_run` is for.
    pub waiting_run_count: usize,
    /// Success rate over today's runs, `None` when no message was attempted today.
    pub success_rate_today_pct: Option<f64>,
    pub last_run_time: Option<DateTime<Utc>>,
    pub message_text: String,
}

/// Persistent user settings matching `SettingsService` keys in v2.2.0.
///
/// `#[serde(default)]` keeps older `settings.json` files loadable when new fields are added.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct AppSettings {
    pub message_text: String,
    pub randomize_normal_messages: bool,
    /// The user's own random-message pool. `None` means the built-in phrases are used; `Some`
    /// (even an empty list) is the user's choice and is used as it is.
    pub random_messages: Option<Vec<String>>,
    pub interval_hours: u8,
    pub last_run: Option<DateTime<Utc>>,
    pub is_scheduled: bool,
    pub skip_unreachable_users: bool,
    pub chat_priority: ChatPriority,
    pub use_fixed_time: bool,
    pub fixed_time_hour: u8,
    pub fixed_time_minute: u8,
    pub retry_count_date: Option<NaiveDate>,
    pub retry_count_today: u32,
    pub max_daily_retries: u32,
    pub last_run_failed: bool,
    pub last_run_failure_reason: Option<String>,
    pub battery_anticipation_date: Option<NaiveDate>,
    pub send_on_battery_low: bool,
    /// When the next automatic run is armed in the system alarm clock, if any.
    pub next_run_utc: Option<DateTime<Utc>>,
}

impl AppSettings {
    /// The phrases random mode draws from: the user's pool, or the built-in one when none was set.
    pub fn effective_random_messages(&self) -> Vec<String> {
        match &self.random_messages {
            Some(list) => list.clone(),
            None => builtin_messages(),
        }
    }

    /// Time between two regular runs, in minutes: the interval, or a day for a fixed daily time.
    ///
    /// The run plan uses this together with the time of the next regular run to decide which
    /// chats may be skipped; see [`FriendConfig::is_covered_for_next_run`].
    pub fn run_period_minutes(&self) -> i64 {
        if self.use_fixed_time {
            24 * 60
        } else {
            i64::from(self.interval_hours.clamp(1, 23)) * 60
        }
    }
}

impl Default for AppSettings {
    fn default() -> Self {
        Self {
            message_text: DEFAULT_MESSAGE_TEXT.to_string(),
            randomize_normal_messages: false,
            random_messages: None,
            interval_hours: DEFAULT_INTERVAL_HOURS,
            last_run: None,
            is_scheduled: false,
            skip_unreachable_users: true,
            chat_priority: ChatPriority::Mixed,
            use_fixed_time: false,
            fixed_time_hour: 9,
            fixed_time_minute: 0,
            retry_count_date: None,
            retry_count_today: 0,
            max_daily_retries: 3,
            last_run_failed: false,
            last_run_failure_reason: None,
            battery_anticipation_date: None,
            send_on_battery_low: false,
            next_run_utc: None,
        }
    }
}

/// The random-message pool as the editor shows it.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct RandomMessagesState {
    /// `true` when the user changed the pool, `false` while the built-in phrases are in use.
    pub custom: bool,
    pub messages: Vec<String>,
    /// How many phrases ship with the app, for the "Reset to defaults" label.
    pub builtin_count: usize,
}

/// What was stored after the user saved an edited pool.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SavedRandomMessages {
    pub messages: Vec<String>,
    /// Entries left out because they were empty, too long, duplicates or over the size cap.
    pub dropped: usize,
}

/// Number of built-in phrases.
pub fn builtin_message_count() -> usize {
    RANDOMIZED_STREAK_MESSAGES.len()
}

/// Persistent TikTok WebView session metadata matching `SessionService` in v2.2.0.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default)]
pub struct SessionState {
    pub session_valid: bool,
    pub session_last_check: Option<DateTime<Utc>>,
    pub session_display_name: String,
    pub session_login_ua: Option<String>,
    pub session_profile_photo: Option<String>,
}

impl Default for SessionState {
    fn default() -> Self {
        Self {
            session_valid: false,
            session_last_check: None,
            session_display_name: "User".to_string(),
            session_login_ua: None,
            session_profile_photo: None,
        }
    }
}

/// GitHub Release update information returned by `updater::check_latest_release_json`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct UpdateInfo {
    pub current_version: String,
    pub latest_version: String,
    pub update_available: bool,
    pub release_notes: String,
    pub apk_download_url: Option<String>,
    pub release_page_url: String,
}
