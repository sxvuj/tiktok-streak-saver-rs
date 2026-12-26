# Use the app

This page describes what each part of Streak Saver RS does.

## Schedule runs

In **Settings > Automation**, turn on **Background automation**, and choose one of the following:

- **An interval:** every 1 to 23 hours. The default is 23 hours.
- **A fixed time:** once a day, at your phone's local time. The app warns you if the time is after
  9:00 PM, because hourly retries would run past midnight.

The app counts the next run from the planned time, so the schedule doesn't drift. It restores the
schedule after a restart, an app update, or a time zone change. If there's no network when a run
is due, the app tries again an hour later.

To send one early run when the battery gets low, turn on **Send early when the battery is low**.
This happens at most once a day.

## Manage friends and groups

The **Friends** screen has one tab for friends and one for groups.

- Enter the exact username or group name. If TikTok shows a nickname for a friend, also enter it
  in **Display name**, so the app finds the chat faster.
- To import or export your list as JSON, use the **More** menu.
- If a friend changes their username, update it here.

The app retries a chat a limited number of times. It turns off a chat that can't be found in three
runs in a row.

To choose whether friends or groups go first, use **Settings > Chat order**.

## Choose messages

In **Settings > Messages**, send one message of your own, or turn on **Random messages**. The
random list starts with 49 phrases that you can edit. Each chat gets a different message, and no
message repeats until the whole list is used.

## Check results

- **Today** shows how many chats got their message today, the next run, and the last run. Tap
  **Run now** to start a run, or **Stop** to end it.
- **History** shows every run and the failures for each chat. Tap **Retry failed** to send only
  those messages again. Skipped runs are listed with the reason.

## Use wallpaper colors

In **Settings > Appearance**, turn on **System (Dynamic)** to take the app's colors from your
wallpaper. This needs Android 12 or later. When it's off, the app uses its blue palette.

## Send a bug report

1. In **Settings > Diagnostics**, tap **Send logs**, and save the file.
2. Tap **Report a bug**. A GitHub issue form opens with your app version, Android version, and
   phone model filled in.
3. Attach the log file to the issue.

To watch the log while the app works, tap **Live log**.

> [!IMPORTANT]
> The log never contains your TikTok login, cookies, or session tokens. It does contain the
> usernames of the chats that you message. Check the file before you post it.

## Business Suite inbox

TikTok sends some accounts to a separate Business Suite inbox
([original app issue 35](https://github.com/Jon2G/TiktokStreakSaver/issues/35)). Support for it
isn't confirmed, because it hasn't been tested on an affected account.

- The app tries the page. It types nothing until the open chat matches the chat that you chose.
- If the app can't read the page, it skips the run, tells you, and counts no chat as failed.
- Possible workaround: in the TikTok app, open **Inbox**, tap the menu, and switch the inbox type
  to **Personal**. See
  [TikTok's help page](https://ads.tiktok.com/resources/help/article/how-to-switch-from-the-professional-inbox-to-personal-inbox?lang=en).
  This removes business inbox features, and it might not change the web page.
