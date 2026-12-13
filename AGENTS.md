# Rules for agents: compose-multiplatform-extended

This repository is a fork of JetBrains/compose-multiplatform. What the fork adds lives under
`extended/`, in `gradle-plugins/` and in the `extended-*` workflows; `extended/README.md` describes it.

## 1. No upstream code in the repository

(Owner directive, 2026-12-12.)

- Do not copy another project's source into this repository. No vendoring.
- The one exception is code we have to patch. Keep only the part that is patched, never a whole
  tree, and record the reason beside it: the owner's instruction, quoted, or why the patch is needed.
- Outside code is used as a package or a binary dependency: pip, Maven or Gradle, crates.io, or a
  prebuilt distribution.
- When vendoring looks necessary, raise it with the team leader as "Decision needed" before
  implementing anything.
- The tree this fork inherits from JetBrains/compose-multiplatform is not vendoring: it is the fork.
  The rule is about what we add to it.
