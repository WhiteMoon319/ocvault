#!/usr/bin/env bash
# Only merge the inverse of the one-off v3.0.0 workflow change. Never reset a release branch.
set -euo pipefail
export LC_ALL=C
branch=release/3.0.0-restore
files=(.github/workflows/build-release.yml tools/new_year_release.py tools/restore_new_year.sh)
fail() { echo "::error::$*" >&2; exit 1; }
case ${1:-} in
  check|merge) ;;
  *) fail '用法为 restore_new_year.sh check 或 merge' ;;
esac

git fetch --no-tags origin "refs/heads/$branch:refs/remotes/origin/$branch" \
  refs/heads/main:refs/remotes/origin/main refs/heads/dev:refs/remotes/origin/dev
restore=$(git rev-parse "refs/remotes/origin/$branch")
setup=$(git rev-parse "$restore^")
original=$(git rev-parse "$setup^")
[[ $(git show -s --format=%P "$restore") == "$setup" && $(git show -s --format=%P "$setup") == "$original" ]] || fail '回退分支结构不符'
[[ $(git rev-parse "$restore^{tree}") == "$(git rev-parse "$original^{tree}")" ]] || fail '回退提交没有准确撤销临时提交'
[[ $(git diff --name-only "$original" "$setup") == "$(printf '%s\n' "${files[@]}")" ]] || fail '临时提交包含其他变更'
git merge-base --is-ancestor "$setup" HEAD || fail '标签没有包含临时发布提交'
main=$(git rev-parse refs/remotes/origin/main)
dev=$(git rev-parse refs/remotes/origin/dev)
for tip in "$main" "$dev"; do
  git merge-base --is-ancestor HEAD "$tip" || fail '发布提交尚未进入 main 和 dev'
  if ! git merge-base --is-ancestor "$restore" "$tip"; then
    git diff --quiet "$setup" "$tip" -- "${files[@]}" || fail '发布配置已有其他改动，保留现状供人工核对'
  fi
done
if [[ $1 == check ]]; then
  echo "restore=$restore" >> "${GITHUB_OUTPUT:?}"
  echo "回退分支已核对 $restore"
  exit 0
fi

[[ $restore == "${RESTORE_SHA:?}" ]] || fail '草稿生成后回退分支已移动'
[[ $(git rev-parse HEAD) == "${SOURCE_SHA:?}" ]] || fail '当前提交与签名构建不符'
[[ $(git rev-parse 'refs/tags/v3.0.0^{commit}') == "$SOURCE_SHA" ]] || fail '正式标签与签名构建不符'
[[ $(gh api "repos/${GITHUB_REPOSITORY:?}/releases/tags/v3.0.0" \
  --jq 'select(.tag_name == "v3.0.0" and .draft == false and .prerelease == false and .published_at != null) | .id') == "${RELEASE_ID:?}" ]] || fail '尚未确认目标正式版已公开'

git config user.name 'github-actions[bot]'
git config user.email '41898282+github-actions[bot]@users.noreply.github.com'
merge_into() {
  local tip=$1 other=$2 tree
  if git merge-base --is-ancestor "$restore" "$tip"; then
    echo "$tip"
    return
  fi
  tree=$(git merge-tree --write-tree "$tip" "$other") || fail '合并存在冲突，未推送'
  git diff --quiet "$original" "$tree" -- "${files[@]}" || fail '配置未完全恢复'
  [[ $(git diff --name-only "$tip" "$tree") == "$(printf '%s\n' "${files[@]}")" ]] || fail '合并会改变发布配置以外的文件'
  git commit-tree "$tree" -p "$tip" -p "$other" -m 'ci(release): 3.0.0 已公开，恢复常规发布流程'
}
# Keep the current ancestry between the two branches, even if docs land during the wait.
if [[ $dev == "$main" ]]; then
  new_main=$(merge_into "$main" "$restore")
  new_dev=$new_main
elif git merge-base --is-ancestor "$main" "$dev"; then
  new_main=$(merge_into "$main" "$restore")
  new_dev=$(merge_into "$dev" "$new_main")
elif git merge-base --is-ancestor "$dev" "$main"; then
  new_dev=$(merge_into "$dev" "$restore")
  new_main=$(merge_into "$main" "$new_dev")
else
  new_main=$(merge_into "$main" "$restore")
  new_dev=$(merge_into "$dev" "$restore")
fi
# Two fast-forwards in one transaction. A concurrent push to either branch aborts the update.
git push --atomic origin "$new_main:refs/heads/main" "$new_dev:refs/heads/dev"
echo "常规发布配置已恢复 main=$new_main dev=$new_dev"
