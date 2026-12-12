# Publish an announcement

- Use `$author-announcement` to draft the announcement and update the index.
- Review `announcements/<directory>/en.md` against its commit inventory. Revise the copy, then remove the entire `REVIEW-ONLY-COMMITS` section.
- Preview the Markdown in the `changelog-viewer` app.
- Use `$translate-announcements` to translate, review, and repair the locale files, refresh the index, and validate. This makes paid API calls.
- Sense check the diff, the index should be updated with the correct constraints
- Commit the announcement directory and `announcements/index.json`, then publish to `master`.
