# Contributing to hReader

## Start with an issue

Anything bigger than fixing a typo in a string needs its own [issue](https://github.com/Hiosdra/hReader/issues). Discuss the change there before you open a pull request. If you are not experienced with code, start with just the issue.

**For a bug, include:**

- a screenshot of the problem;
- a description;
- steps to reproduce it.

Also reproduce the bug on your phone with error reporting to Sentry turned on: **Settings → Privacy & diagnostics → Send crash reports and diagnostics**.

**For a feature request, include:**

- a description of the feature;
- why you want it;
- how it will fit into the whole app;
- how it will be useful to users other than you;
- if it changes the UI, prototypes of the changed UI as a photo or video. They can be AI-generated.

## Make the change

Read [AGENTS.md](AGENTS.md) for the product decisions, architecture and style, and [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md) if you change a screen. [Local testing](docs/local-testing.md) shows how to run the app without your own server. Before opening a pull request, run:

```bash
./gradlew lint test assembleDebug
```

## What a pull request needs

- **An issue.** Link it, unless you only fix a typo in a string.
- **Tests.** Every change must have tests that cover it.
- **Videos before and after.** Record the changed part of the app on your real phone, before and after the pull request. It has to be a physical device, not an emulator and not something running inside an agent. Attach the videos to the pull request, not to the repository files.
- **Screenshots before and after** of the changed part.
- **An approved code review from your own agent.** Use a clean context, for example a subagent with a clean context or a new thread in your agent app.
  - The review must cover code quality, clean code, bugs, UX, looks, user-friendliness and security.
  - The reviewing model must be at least as good as Opus, Sol, Neon or DeepSeek V4.1 Flash 1214.
  - Attach a screenshot of that part of the conversation, with the name of the selected model visible.

## Contributor license agreement

hReader is distributed under [AGPL-3.0-only](LICENSE). You keep the copyright to your work. The [hReader CLA 1.0.0](https://github.com/Hiosdra/hReader/blob/26d7027bd20646b37cb55967994e0988f098721d/CLA.md) also lets the project owner release hReader under other terms, including paid closed-source ones. Read it and the [contributor privacy notice](https://github.com/Hiosdra/hReader/blob/65311917227a8a2d88988c5540745d59335c9884/CONTRIBUTOR_PRIVACY.md) before you contribute.

1. Open a pull request and sign through the CLA Assistant link posted there. You sign once per version of the agreement.
2. Post `/cla 1.0.0` as a separate comment on every pull request. Later commits to the same pull request need no new comment.
3. Every other author of commits in the pull request does the same.

Both `license/cla` and `CLA / PR confirmation 1.0.0` must pass before a merge. Disclose third-party and generated material in the pull request description. If an employer or client owns rights in your work, write to oskardrozdadev@gmail.com before submitting it. Never post personal details or employer documents in a pull request.

By submitting a pull request without signing, you do not grant the additional rights in the CLA, and the change cannot be merged.
