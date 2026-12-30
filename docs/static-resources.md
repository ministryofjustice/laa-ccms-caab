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
the header is inline and wrap when space is limited. The strip below the
navigation (`partials/phase-banner.html`) shows the provider firm the user is acting for on
every page, beside the case details when there is an active case. On mobile the firm has its
own row above the case. The link to change provider is only shown on Home, to users with more
than one firm.

### Rebuild with Gradle

Alternatively, run the Gradle task, which runs `npm ci` and then the same build:

```sh
./gradlew buildFrontend
```

If Gradle reports `A problem occurred starting process 'command 'npm''` but `npm --version`
works in the same terminal, try a fresh Gradle daemon with `./gradlew buildFrontend --no-daemon`.
