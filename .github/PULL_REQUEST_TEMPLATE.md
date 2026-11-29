## What changed

<!-- One paragraph. Name the effect someone using the app notices, not the diff. -->

## Why it matters

<!--
Release notes are generated from merged pull requests: tagging vX.Y.Z runs
gh release create --generate-notes, which lists every PR title since the previous
tag, linked. There is no changelog file.

So the PR *title* is a release-note line and has to stand on its own:
"fix: routines sync from Hevy again", not "fix: FlexApiService pageSize".
-->

## Verification

<!-- Paste real command output. A claim without a run is not verification. -->

```
./scripts/verify.sh --all
```

Device checks, if the change is visible: state the device, font scale, and the
themes you looked at.

## Checklist

- [ ] Title reads as a release-note line
- [ ] `scripts/verify.sh --all` passes; new logic has a test
- [ ] Visible changes checked on a device at font scale 1.3, light and dark
- [ ] `PRODUCT.md`, `DESIGN.md`, `README.md` or `AGENTS.md` updated if what they describe changed
- [ ] No new dependency, Room schema change, or persisted-key rename without agreement
