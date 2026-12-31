## Recreating frontend static resources (CCMS stylesheets)

> **_INFORMATION:_**  When cloning this project for the first time, you do not need
> to run gulp as the static resources should already be created within the project.
> This tool is just in case you wish to recreate them.

To provide a clean way of recreating the static resources, a gulp workflow has been implemented. This
helps automate the creation of frontend static resources when new versions of frontend toolkits
have been released, and to compile the projects own style sheets into a minified format for better
browser performance for the end user.

### Rebuild with npm

Use a current Node.js LTS release with npm. From the project root, install the locked dev
dependencies and run the project's local Gulp task. No global installation of Gulp is needed.

```sh
npm ci
npm run build:frontend
```

The task compiles the stylesheets into `src/main/resources/static/ccms` and copies vendor
files into `src/main/resources/static/assets`. Review and commit the regenerated files with
the dependency update. MoJ Frontend 13 uses `pkg:` imports for GOV.UK Sass, which Gulp
resolves with Sass's Node package importer. `moj.scss` configures GOV.UK before loading
MoJ to keep asset URLs under `/civil/assets/`.

The shared header uses MoJ's identity and account markup. The service name in GOV.UK
Service Navigation links to Home. The account details can use the remaining space when
the header is inline and wrap when space is limited. The provider firm is shown under
the username on every page. On Home it links to the provider switch page for users with more
than one firm. The phase banner is only shown when
there is an active case.

The generated `moj.css` already includes GOV.UK styles. Replace the previous bundle with
the regenerated output; appending it would duplicate component rules and font declarations.

### Rebuild with Gradle

Alternatively, run the Gradle task, which runs `npm ci` and then the same build:

```sh
./gradlew buildFrontend
```

If Gradle reports `A problem occurred starting process 'command 'npm''` but `npm --version`
works in the same terminal, try a fresh Gradle daemon with `./gradlew buildFrontend --no-daemon`.

### Dependency pull requests

GitHub Actions rebuilds assets when a pull request changes `package.json` or
`package-lock.json`. On ordinary PRs, the check fails if the rebuilt files differ from the
committed files. On an npm Dependabot PR to the default branch that changes only those
manifests, a separate workflow commits the generated files to the same PR. It does not run
npm, execute PR code, or overwrite a newer PR head. The `[dependabot skip]` commit marker
lets Dependabot replace the generated commit during a rebase, triggering a rebuild.

This requires a GitHub app to be installed on this repository with the **Contents:
Read and write** permission. The pipeline uses the `LAA_CCMS_CAAB_SERVICE_APP_ID` Actions variable
and `LAA_CCMS_CAAB_SERVICE_KEY` Actions secret. The App token is scoped to
this repository and lets the generated commit trigger the existing push-based feature build.
The publisher workflow must be on the default branch before it can run. If write-back is
unavailable or the PR needs source changes as part of the upgrade, rebuild and commit the
assets manually.
