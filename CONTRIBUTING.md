# Contributing

Thank you for your interest. This project carries one idea: write what is the same once, declare where it applies, and program only the difference. A contribution is a good fit when it makes that idea clearer or more useful.

By taking part you agree to the [code of conduct](CODE_OF_CONDUCT.md).

## First an issue, then a pull request

1. **Open an issue** that describes the problem or the idea, before you write code. That way nobody works on something that does not fit. Typos and broken links need no issue.
2. **Wait for a short yes** from a maintainer.
3. **Open a small pull request** that does one thing and links the issue.

Security problems do not belong in an issue. See [SECURITY.md](SECURITY.md).

## What a pull request needs

- **Green tests.** Every pull request runs the same tests that you can run yourself:

  ```bash
  cd java
  mvn verify
  ```

  You need Java 21 and Maven. A test starts the Node.js build, so you need Node.js 24 as well. A change under `node/` runs its own checks too:

  ```bash
  cd node
  npm ci && npm run check && npm test
  ```

  The tests on PostgreSQL and in a browser run only where `POSTGRES_URL` and `CHROME` name one, as [here](.github/workflows/test.yml).
- **Tests for new behaviour.** Where the contract describes the behaviour, the [test skeleton](java/examples/src/test/java/cloud/debraighter/hexagon/examples/ContractSuite.java) derives the tests. Only what the contract does not say needs a test of its own.
- **Aspects that stay independent.** Each module can be used alone or together with the others. No aspect depends on another.
- **Contracts without extensions.** OpenAPI and AsyncAPI files stay plain. What they cannot say belongs in the weave file.
- **Updated documentation**, in English, if something changes for the reader.

## A new language

Implementations in other languages are welcome. They use the same contracts and the same [weave file](schema/weave.schema.json) and show the same behaviour, so that the examples and tests can be shared. Please open an issue with the "New language" form first, so that we can agree on the first small step.

## Sign your commits off

We do not ask for a contributor agreement. Instead, every commit carries a line that confirms the [Developer Certificate of Origin](https://developercertificate.org/): you wrote the change or have the right to submit it under the [license](LICENSE) of this project.

```
Signed-off-by: Your Name <you@example.org>
```

`git commit -s` adds the line. The address may be the [noreply address](https://docs.github.com/en/account-and-profile/setting-up-and-managing-your-personal-account-on-github/managing-email-preferences/setting-your-commit-email-address) that GitHub gives you.
