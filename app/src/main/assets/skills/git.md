---
name: git
description: Git workflows, commands, branching, merges, conflicts and recovery.
triggers: git, github, gitlab, commit, branch, merge, rebase, pull request, merge conflict, stash, cherry-pick, git push, git pull, undo commit, revert
---
# Git

## Daily workflow
```bash
git switch -c feature/x          # new branch
git add -p                        # stage hunks deliberately
git commit -m "Add X to fix Y"    # imperative, why > what
git pull --rebase origin main     # stay current
git push -u origin feature/x
```
Commit messages: summary ≤ 50 chars, imperative mood, blank line, body explains why. Small focused commits.

## Undo and recovery (safest first)
- Unstage: `git restore --staged file`.
- Discard local changes to a file: `git restore file` (destructive for that file).
- Amend last commit (not yet pushed): `git commit --amend`.
- Undo last commit, keep changes: `git reset --soft HEAD~1`.
- Undo a pushed commit safely: `git revert <sha>` (new commit, no history rewrite).
- Lost commit/branch: `git reflog`, then `git switch -c rescue <sha>`.
- Hard reset (`git reset --hard`) destroys uncommitted work: warn first, suggest `git stash` before.
- Never force-push shared branches; if needed on your own branch use `git push --force-with-lease`.

## Merge conflicts
1. `git status` to list conflicted files.
2. Open each: between `<<<<<<<` (yours), `=======`, `>>>>>>>` (theirs). Keep the correct combination, delete markers.
3. `git add file`, then `git commit` (merge) or `git rebase --continue`.
4. Abort if lost: `git merge --abort` / `git rebase --abort`.
Run tests after resolving.

## Branching models
- Trunk-based: short-lived branches, merge to main daily, feature flags.
- GitHub flow: branch → PR → review → merge → deploy.
- Git flow: develop/release/hotfix branches for scheduled releases.

## Useful commands
- History: `git log --oneline --graph --decorate --all`, `git log -p file`, `git blame file`, `git show sha`.
- Search: `git log -S "text"` (pickaxe), `git grep pattern`.
- Stash: `git stash push -m msg`, `git stash list`, `git stash pop`.
- Cherry-pick: `git cherry-pick sha`.
- Interactive cleanup before PR: `git rebase -i main` (squash/fixup/reword) on your own branch only.
- Find the bad commit: `git bisect start; git bisect bad; git bisect good <sha>`.
- Tags: `git tag -a v1.2.0 -m "Release"`, `git push --tags`.
- Remotes: `git remote -v`, `git fetch --prune`.

## .gitignore and secrets
Ignore build outputs, dependencies, .env, IDE files. If a secret was committed: rotate it immediately (history rewriting alone is not enough), then remove with `git filter-repo` and force-push with team coordination.

## Large files
Git LFS for binaries; avoid committing models/datasets directly.

## Output
Exact commands in a ```bash block in order, with a one-line explanation each, and a warning on anything that rewrites history or deletes work.
