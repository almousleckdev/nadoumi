# Split the High-level Postgraduate scholarship into one per program and level

**Status:** approved 2026-11-26.

## Intent
Each program and degree level becomes its own scholarship listing, replacing the single combined record seeded by V144.

## Goals
- 82 scholarships (55 Master, 27 PhD), the same program/level set as V144. A program listed under several colleges appears once per level.
- Title: `Master's in <Program> (CSC High-level Postgraduate Scholarship)`, or `PhD in ...`.
- Each record carries only its level's stipend, off-campus accommodation subsidy, age limit and degree requirement. PhD study plans need the Chinese supervisor's signature.
- Journalism and Communication and International Chinese Language Education are Chinese-taught, with no English test requirement. All others allow both languages.
- Staff edits on the combined record (images, flags, fees, application settings, confidential linkage) are copied to every new record.
- All new records are DRAFT.
- The combined record is set to DRAFT and INACTIVE, never deleted.

## Non-goals
- Publishing (staff do it; publishing notifies students).
- Bulk-publish tooling, and any schema or UI change.

## Constraints
- V144 is immutable; this ships as V145 and is idempotent per slug.
- No text or slug names the institution. The linkage is copied row to row inside SQL and never written as a literal.

## Approaches
1. **Flyway V145 (chosen):** repeatable across environments and reviewable, but a large file.
2. Entry in the admin dashboard: no code, but 82 manual forms and likely mistakes.
3. A script calling the staff API: runs the application's validation, but needs credentials and a run per environment.

## Left to the builder
Slug format, how the SQL avoids repeating shared text, and verification.
