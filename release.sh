#!/usr/bin/env bash
# Run locally after reviewing and pushing the release commit.
set -euo pipefail
repo=Maxfletcherd/SavePoint
version=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[A-Za-z0-9.-]+)?$ ]]
[[ -z "$(git status --porcelain)" ]]
sha=$(git rev-parse HEAD)
[[ "$(gh api "repos/$repo/commits/main" --jq .sha)" == "$sha" ]]
[[ "$(gh repo view "$repo" --json isPrivate --jq .isPrivate)" == true ]]
gh run list -R "$repo" --commit "$sha" --workflow android.yml --json conclusion --jq '.[0].conclusion' | grep -qx success
bash test.sh
bash sign-local.sh
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs SavePoint.apk | grep -F 'certificate SHA-256 digest: 6f34e506ee4bf6cbedd30042234580f386b8be6c553e91047fbeee2f477928de'
shasum -a 256 -c SHA256SUMS
flags=()
if [[ "$version" == *-* ]]; then flags+=(--prerelease); fi
gh release create "v$version" SavePoint.apk SHA256SUMS --repo "$repo" --target "$sha" --title "SavePoint $version" --notes-file RELEASE.md "${flags[@]}"
