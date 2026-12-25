# How to contribute

Thank you for your interest in Streak Saver RS. Bug reports, fixes, and documentation changes are
welcome.

## Before you begin

- Read the [code of conduct](CODE_OF_CONDUCT.md).
- Search the [existing issues](https://github.com/sxvuj/tiktok-streak-saver-rs/issues).
- For a large change, open an issue first to discuss it.

## Report a bug

Use the [bug report form](https://github.com/sxvuj/tiktok-streak-saver-rs/issues/new?template=bug_report.yml),
and attach the log from **Settings > Diagnostics > Send logs**. Check the log first, because it
contains the usernames of the chats that you message.

## Send a pull request

1. Fork the repository, and create a branch.
2. Make your change. Keep each pull request to one topic.
3. [Run the checks](guides/build.md#run-the-checks).
4. If you changed a page script, run the tests in `scripts/js-test`:

   ```bash
   cd scripts/js-test
   npm ci
   npm test
   ```

5. Add a line to `CHANGELOG.md` if users can notice the change.
6. Open the pull request, and describe what changed and how you tested it.

Your contribution is licensed under the [MIT License](LICENSE).

## Writing style

Documentation follows the
[Google developer documentation style guide](https://developers.google.com/style). In short:

- Use sentence case for headings.
- Address the reader as "you".
- Use numbered lists for steps.
- Use the serial comma.
- Write descriptive link text, and add alt text to images.

This project doesn't use em dashes.
