# Contributing to Mosavi Android

Thank you for contributing to Mosavi Android. Repository metadata, public
documentation, and code comments must be written in English so that the public
history remains consistent and accessible.

## Code of Conduct

Everyone taking part in this project is expected to follow the
[Code of Conduct](CODE_OF_CONDUCT.md).

## Trademarks

Contributions are welcome, but the Mosavi name, logo, and icons are not
licensed for reuse. See [TRADEMARKS.md](TRADEMARKS.md) before publishing a
fork.

## Commit Messages

Use the Conventional Commits format:

```text
<type>(<optional-scope>): <imperative summary>
```

Allowed types:

- `feat`: a new user-visible capability
- `fix`: a bug fix
- `refactor`: a code change without a behavior change
- `test`: test additions or corrections
- `docs`: documentation-only changes
- `build`: Gradle or dependency changes
- `ci`: continuous-integration changes
- `chore`: repository maintenance
- `perf`: a performance improvement

Examples:

```text
feat(nostr): add external relay transport diagnostics
fix(nostr): reject invalid NIP-44 padding
refactor(sdk)!: remove the deprecated platform delegate defaults
build(sdk): expose Moshi as an api dependency
```

Requirements:

- Write the subject and body in English.
- Keep the subject at 72 characters or fewer.
- Use an imperative summary and do not end it with a period.
- Use `!` before `:` for a breaking change and explain the impact in the body.
- Keep each commit focused on one logical change.

Scopes follow the Gradle modules (`sdk`, `app`, `base`) or a package
inside `:sdk` (`nostr`, `net`, `kv`, `repo`, `cache`, `util`).

## Pull Requests

Pull request titles follow the same Conventional Commits format because the
title becomes the commit subject when the pull request is squash-merged.

Every pull request must:

- use an English title and description;
- complete all sections in the pull request template;
- explain what changed and why;
- list the validation that was performed;
- identify breaking changes explicitly, or state `None.`;
- update documentation and tests when public behavior changes;
- disclose new dependencies or third-party source material.

Draft pull requests may contain incomplete implementation details, but their
title and description must still follow the repository format.

## Validation

Before requesting review, run the checks relevant to the change:

```bash
./gradlew testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew lint
```

If a check was not run, explain why in the pull request's `Testing` section.

Do not commit `local.properties`, keystores, signing credentials, or API keys.

Report a suspected vulnerability privately as described in
[SECURITY.md](SECURITY.md) instead of opening a pull request or issue.

## Licensing

Contributions are licensed under the GNU Affero General Public License v3.0,
the same terms as the repository. See [LICENSE](LICENSE).

## Merge Policy

- Changes to the default branch must be made through a pull request.
- Required checks and review discussions must be resolved before merging.
- Pull requests are squash-merged to keep a linear public history.
- Force pushes and direct commits to the default branch are not allowed.

## Releases

- Use semantic version tags without a `v` prefix, for example `0.2.0`.
- Create annotated tags only from a commit on the default branch after
  validation passes.
- Write tag annotations and release notes in English.
- Published tags must not be moved or deleted.
