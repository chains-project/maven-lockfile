# Security Policy

## Supported Versions

| Version | Supported          |
| ------- | ------------------ |
| 6.x     | :white_check_mark: |
| 5.x     | :white_check_mark: |
| < 5.0   | :x:                |

Security fixes are made on `main` and released in the next 6.x version. They are
also backported to the `5.x` branch and released as a 5.x version, so that users
can move to 6.x, which needs the lockfile to be regenerated, on their own
schedule. Only the latest release of each line gets fixes.

5.x is supported for a transition period after 6.0.0. Its end of support will be
announced in this file.

## Reporting a Vulnerability

If you find a vulnerability in Maven-Lockfile, there are two preferred ways to report
it.

> If none of these ways work for you, please reach out to us by email **without
> disclosing the vulnerability** to discuss alternatives.

### Report a vulnerability using GitHub Security Advisories (if you have a GitHub account)

Send an email to any of the CHAINS project members listed in
[https://github.com/chains-project](Github Page), and say that you've found a vulnerability.
**Do not** disclose any details. The member will create a
[Security Advisory](https://docs.github.com/en/code-security/security-advisories/about-github-security-advisories)
and invite you to it, where you can then safely disclose the vulnerability.

### Report a vulnerability by encrypted email (if you don't have a GitHub account)

Some members have public PGP keys that you can use to encrypt a
message, for example using `gpg`. If you write down the vulnerability
in a file `vuln.txt`, you can encrypt it with `gpg` like so:

```bash
$ gpg --recv-keys <key_fingerprint> # fetch the key
$ gpg --encrypt --armor -r <key_fingerprints> vuln.txt # encrypt the message
```

This creates a file `vuln.txt.asc` that you can then attach to an email.