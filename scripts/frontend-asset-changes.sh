#!/usr/bin/env bash
set -euo pipefail
export LC_ALL=C

static=src/main/resources/static
local_image=$static/assets/images/laa.png
generated="$static/(ccms/(assessment-get|ccms|moj)\.css"
generated+='|assets/(govuk|moj)/all\.bundle\.js(\.map)?'
generated+='|assets/accessible-autocomplete/accessible-autocomplete\.min\.(css|js(\.map)?)'
generated+='|assets/manifest\.json'
generated+='|assets/fonts/[a-zA-Z0-9][a-zA-Z0-9._-]*\.woff2?'
generated+='|assets/images/[a-zA-Z0-9][a-zA-Z0-9._-]*\.(gif|ico|jpe?g|png|svg|webp))'

log() {
  printf 'Frontend assets: %s\n' "$1" >&2
}

fail() {
  log "Error: $1"
  exit 1
}

collect() {
  local destination=$1 name count pattern="^${generated}$"
  scratch=$(mktemp -d)
  trap 'rm -f "$scratch/paths" "$scratch/entries"; rmdir "$scratch"' EXIT

  log "Checking generated files under $static against HEAD (including new files)."
  git diff HEAD --name-only --no-renames -z -- "$static/" > "$scratch/paths"
  git ls-files --others --exclude-standard -z -- "$static/" >> "$scratch/paths"
  while IFS= read -r -d '' name; do
    if [[ ! "$name" =~ $pattern || "$name" == "$local_image" || ! -f "$name" || -L "$name" ]]; then
      fail "Unexpected build output: $(printf '%q' "$name")"
    fi
    log "Adding changed file: $name"
    base64 < "$name" | tr -d '\r\n' | jq -Rsc --arg path "$name" '{path: $path, contents: .}'
  done < "$scratch/paths" > "$scratch/entries"

  if [[ -s "$scratch/entries" ]]; then
    jq -cs 'unique_by(.path)' "$scratch/entries" > "$destination"
    count=$(jq -er 'length' "$destination")
    log "Wrote $count changed file(s) to the build artifact."
  else
    : > "$destination"
    log "Generated files match HEAD; no artifact to publish."
  fi
}

prepare() {
  local source=$1 size max_size=$((10 * 1024 * 1024))
  log "Reading the generated asset artifact."
  size=$(wc -c < "$source")
  size=$((size))
  (( size <= max_size )) || fail "Artifact is too large ($size bytes; limit: $max_size bytes)."
  log "Validating artifact paths and contents ($size bytes)."

  jq -es --arg generated "$generated" --arg local_image "$local_image" \
    --arg repo "$2" --arg branch "$3" --arg head "$4" '
    def valid_entry:
      type == "object" and keys == ["contents", "path"] and
      (.path | type == "string" and . != $local_image and test("\\A(" + $generated + ")\\z")) and
      (.contents | type == "string" and length % 4 == 0 and test("\\A[A-Za-z0-9+/]+={0,2}\\z"));

    if length != 1 or (.[0] | type != "array" or length == 0) then
      error("Expected a nonempty list of generated files")
    else .[0] end
    | if (all(.[]; valid_entry) | not) then
        error("Unexpected generated path or invalid file contents")
      elif (map(.path) | unique | length) != length then
        error("Duplicate generated paths")
      else
        {
          query: "mutation ($input: CreateCommitOnBranchInput!) { createCommitOnBranch(input: $input) { commit { url } } }",
          variables: {input: {
            branch: {repositoryNameWithOwner: $repo, branchName: $branch},
            expectedHeadOid: $head,
            message: {headline: "chore: rebuild frontend assets [dependabot skip]"},
            fileChanges: {additions: .}
          }}
        }
      end
  ' "$source"
  log "Validation passed. Prepared a commit for $(printf '%q' "$3") at expected HEAD $(printf '%q' "$4"); nothing has been pushed yet."
}

case "${1:-}:$#" in
  collect:2) collect "$2" ;;
  prepare:5) prepare "$2" "$3" "$4" "$5" ;;
  *) fail "Usage: $0 collect ARTIFACT | prepare ARTIFACT REPOSITORY BRANCH HEAD" ;;
esac
