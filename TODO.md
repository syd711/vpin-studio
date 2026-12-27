- review the cabinet monitor

## Report issues from the Studio as GitHub issues

Let users report an error from within the Studio, which ends up as an issue in `syd711/vpin-studio`.

**Main decision: who is the issue posted as?** GitHub has no anonymous issue creation. A token must not ship in the
Studio: it can be extracted from the jar, and GitHub's secret scanning revokes tokens found in public repos.

| | A: Prefilled browser page | B: Relay on the VPin Mania server | C: GitHub login in the Studio |
|---|---|---|---|
| How | Studio opens `github.com/syd711/vpin-studio/issues/new?...` with title and body filled in | Studio posts the report to Mania, which creates the issue with a GitHub App or bot token | OAuth device flow, then the Studio posts through the API |
| User needs a GitHub account | Yes | No | Yes |
| Automatic | One click on "Submit" | Fully | Fully after login |
| Questions to the reporter possible | Yes | Only with contact details | Yes |
| Spam risk | Low | Has to be handled | Low |
| Effort | Small | Medium, including the backend | Medium |

**Recommendation:** start with A, add B later if too many users have no GitHub account (dialog, details and redaction
are reused). Always keep a user confirmation before sending.

Open question: A first, or reports without a GitHub account (B) from the start?

### For every option
- [ ] Report dialog: title, description, steps to reproduce, editable preview of exactly what gets sent
- [ ] Automatic details: Studio + server version, OS, Java runtime, frontend, VPX version, last error with stack trace
- [ ] Entry points: support page (`SupportPreferencesController`) and a "Report issue" button in error dialogs
- [ ] Global `UncaughtExceptionHandler` in the Studio (none found so far)
- [ ] Redaction, issues are public: user names in paths, IPs, tokens, webhook URLs, emails
- [ ] Replace `.github/ISSUE_TEMPLATE/bug_report.md` (asks for browser/smartphone) with an issue form the Studio can prefill

### Only for B
- [ ] GitHub App or fine-grained token limited to "Issues: write" on this repo, stored on the Mania server
  (`DiscordBotService.php` is the pattern for calls with a server-side token)
- [ ] Endpoint with a rate limit per IP or installation and a size limit (no throttling found in the backend)
- [ ] Duplicate detection: hash of the stack trace, known errors are added to the existing issue
- [ ] Label such as `from-studio` and a switch to turn the endpoint off

### Limits
- The GitHub issue API has no file upload: short log excerpt in the text, the user drags the zip into the browser page
  (A), or private storage on Mania (B)
- The zip of `/system/download/logs` must not be made public, it also contains the PinUP Popper database
- The URL of option A is limited to roughly 8 KB: shorten long stack traces or copy them to the clipboard
