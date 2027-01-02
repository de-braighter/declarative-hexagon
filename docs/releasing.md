# Releasing

A release publishes two images and the packages of the Node.js build, all in one version:

- `ghcr.io/de-braighter/hexagon-node` and `ghcr.io/de-braighter/hexagon-java`, with the tags `0.1.0` and `0.1`. The second one moves with every correction.
- `@de-braighter/hexagon-…` on npm, one package for each folder of `node/`, as JavaScript with types. `node/release/pack.ts` writes them from the TypeScript of the repository.

The Java build has no packages on Maven Central yet.

## Making one

1. Set the version, and merge that to `main`. It stands in `node/start/package.json`, in the packages of the documents, in `java/pom.xml` and the modules below it (there with `-SNAPSHOT`), in `Project.java` of the generator, and in what the door for agents says of itself in both builds. `node node/release/check-version.ts v0.2.10` names the main ones that differ.
   Before 1.0, a build of another `minor` refuses a package until its `package.yaml` names that `minor`, see [running](running.md#the-package).
2. Publish a release on GitHub with the tag `v0.1.0` on `main`. The workflow [`release.yml`](../.github/workflows/release.yml) compares the tag with the versions, builds both images for `linux/amd64` and `linux/arm64`, runs a package in each on a machine of that kind, and publishes them. A tag moves only when all of them work.
3. The same workflow hands the packages to npm with `npm stage publish`. Nobody can install them yet. A maintainer looks at them under "Staged Packages" on npmjs.com and approves them with a second factor.

If an image fails, run the workflow by hand on `main` with the tag of the release. That publishes the images again and leaves the packages out. If only the packages fail, run the failed job of the release again.

A version on npm cannot be used a second time. What is wrong is corrected in the next one.

## What has to be there once

- The organisation `de-braighter` on npmjs.com, which owns the scope `@de-braighter`.
- A granular access token of npm with the permission "Read and write (stage only)" for that scope, as the secret `NPM_TOKEN` of the repository. It cannot publish by itself.
- After the first release, both images set to public under "Packages" of the organisation on GitHub, which keeps a new image private.

To look at the packages without a release:

```bash
cd node && npm ci && node release/pack.ts 0.1.0 /tmp/packages
```
