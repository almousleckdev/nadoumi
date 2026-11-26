# Split High-level Postgraduate Scholarship Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the combined scholarship with 82 draft scholarships, one per program and degree level.

**Architecture:** First guard image deletion so records can safely share media. Then Flyway V145 fills a temporary table of (name, level, teaching language) and copies the combined record and its child tables to one new scholarship per row with set-based SQL.

**Tech Stack:** Java 21, Spring Boot, MyBatis, Flyway, MySQL 8.4, JUnit 5, Testcontainers.

**Spec:** `docs/superpowers/specs/2026-11-26-split-high-level-postgraduate-scholarship-design.md`

## Global Constraints

- 82 records: 55 `MASTER`, 27 `PHD`; the names are exactly those V144 puts in `nad_scholarship_field`.
- Source slug: `scholarship-high-level-postgraduate-program`.
- Title: `Master's in <Program> (CSC High-level Postgraduate Scholarship)` or `PhD in <Program> (CSC High-level Postgraduate Scholarship)`.
- Slug: equal to `Slugs.slugify(title)`, e.g. `master-s-in-silviculture-csc-high-level-postgraduate-scholarship`.
- New records: `publish_status='DRAFT'`, `status='ACTIVE'`, `reference_code`, `published_at` and `slots` null.
- Source record: becomes `publish_status='DRAFT'`, `status='INACTIVE'`; never deleted.
- No text or slug names the institution. V144 is not edited.
- No commits unless the user asks; never commit to `master`.

## Review Focus

- Staff replace one record's hero or cover: the other records keep the image (Task 1).
- Staff-edited images, fees, flags and confidential linkage reach every new record (Task 2).
- A new record's slug already exists: that program is skipped, and the existing row and its children stay untouched (Task 2).
- Source record absent or renamed (slug changed): V145 inserts nothing and does not fail (Task 2).
- Confidentiality: no new title, slug or prose names a university, and drafts are absent from `v_scholarship_student` (Task 2).

---

### Task 1: Keep shared media alive

**Files:**
- Modify: `nadoumi-modules/nadoumi-scholarship/src/main/java/com/nadoumi/scholarship/mapper/ScholarshipMapper.java`
- Modify: `nadoumi-modules/nadoumi-scholarship/src/main/resources/mapper/scholarship/ScholarshipMapper.xml`
- Modify: `nadoumi-modules/nadoumi-scholarship/src/main/java/com/nadoumi/scholarship/service/ScholarshipAdminService.java` (`retire`)
- Test: `nadoumi-modules/nadoumi-scholarship/src/test/java/com/nadoumi/scholarship/service/ScholarshipAdminServiceTest.java`

**Interfaces:**
- Produces: `int countMediaReferences(@Param("mediaId") long mediaId)`: number of scholarships whose `hero_media_id` or `cover_media_id` equals `mediaId`.

- [ ] **Step 1:** Add `shouldKeepPreviousMedia_whenAnotherScholarshipStillUsesIt`: stub `mapper.countMediaReferences(OLD_MEDIA_ID)` to return 1, upload a new cover, and `verify(media, never()).softDelete(anyLong(), anyLong())`. Add the same case for hero.
- [ ] **Step 2:** Run `mvn -q -pl nadoumi-modules/nadoumi-scholarship -am test`. Expected: fails to compile (method missing).
- [ ] **Step 3:** Add the mapper method and select. `retire` soft-deletes only when the count is 0; it already runs after the new id is stored.
- [ ] **Step 4:** Run the same command. Expected: PASS, including the existing retire tests.

### Task 2: V145 split migration

**Files:**
- Create: `ruoyi-admin/src/main/resources/db/migration/V145__nad_scholarship_split_by_program_seed.sql`
- Modify: `ruoyi-admin/src/test/java/com/ruoyi/db/FlywayMigrationsIT.java`
- Modify: `docs/DATABASE_DESIGN.md` (entry after V144)

**Interfaces:**
- Produces: 82 rows with `create_by='flyway-V145'`. This marker gates every child insert, so a pre-existing slug is never touched.

**Values per new record** (anything not listed is copied from the source row or its child rows, including `policy`, `renewal_conditions`, fees, application settings, images, flags, `workflow_definition_code`, and every column of `nad_scholarship_internal`, copied by `insert ... select`):

| Item | MASTER | PHD |
|---|---|---|
| `summary` | `Fully funded Chinese Government Scholarship for a Master's in <Program>, starting in the 2027/2028 academic year (Type B, high-level postgraduate program).` | same with `a PhD in <Program>` |
| `field`, and the single `nad_scholarship_field` row | `<Program>`, level `MASTER` | `<Program>`, level `PHD` |
| `nad_scholarship_level`, `_level_stipend` | `MASTER` only, 3000 | `PHD` only, 3500 |
| Off-campus subsidy | CNY 700 per month | CNY 1,000 per month |
| `age_max` | 35 | 40 |
| Required degree | bachelor's in a related major | master's in a related major |
| `STUDY_PLAN` note | `At least 3,000 characters or words, in Chinese or English.` | the same plus ` It must be signed by your Chinese supervisor.` |

- `benefits` and `requirements` repeat V144's lines with only this level's stipend, subsidy, degree and age. The `ACCOMMODATION` and `STIPEND` coverage details do the same.
- `teaching_language` is `BOTH`, except `Journalism and Communication` and `International Chinese Language Education`, which are `CHINESE`. For those two, `ielts_min` and `toefl_min` are null, and the requirements prose, eligibility notes and `LANGUAGE_TEST_REPORT` note mention only HSK 4 (total at least 200, no sub-score below 60). Their names carry no `(Chinese-taught)` suffix.
- The source row is retired last, and only if at least one `flyway-V145` row exists.
- The header comment gives the manual rollback: delete the `flyway-V145` rows (this fails by design if applications reference them), then set the source back to `ACTIVE`.

- [ ] **Step 1:** Write `highLevelScholarship_isSplitPerProgramAndLevel`. Migrate to target `144`. On the source row set `cover_image_url='/c.jpg'`, `service_fee_amount=150`, `service_fee_currency='USD'`, and insert a `nad_university` plus a `nad_scholarship_internal` row for it. Insert one unrelated scholarship using the slug `master-s-in-botany-csc-high-level-postgraduate-scholarship`, then migrate to the end. Assert:
  - 81 `flyway-V145` rows: 54 Master (Botany is skipped) and 27 PhD.
  - The pre-existing Botany row has no children.
  - Every new row has exactly 1 level, 1 stipend and 1 field row, 11 document requirements, 4 coverage rows and 1 internal row with that university.
  - Every new row has the copied cover and service fee, is `DRAFT`, and has null `slots` and `reference_code`.
  - Silviculture Master: `age_max` 35, stipend 3000.00. Silviculture PhD: 40, 3500.00.
  - Journalism: `CHINESE`, null `ielts_min`, and `requirements` has no `IELTS`.
  - No Master row's `benefits` or coverage detail contains `3,500` or `PhD`; no PhD row's contains `3,000` or `Master`.
  - No new title, slug, summary, benefits, requirements or policy contains the inserted university's name.
  - The source is `DRAFT` / `INACTIVE`; `v_scholarship_student` has none of the new ids.
- [ ] **Step 2:** Add `splitMigration_doesNothing_whenSourceIsMissing`: migrate to `144`, delete the source, migrate. Assert 0 `flyway-V145` rows.
- [ ] **Step 3:** Add a Java assertion in the first test that each new row's `slug` equals `Slugs.slugify(title)`.
- [ ] **Step 4:** Raise the migration counts: line 111 from `134` to `136`, line 468 from `133` to `135`, and update their comments to V145. Both are one behind today because of V144, which is why `master` CI fails.
- [ ] **Step 5:** With Docker running, run `mvn -B -ntp clean verify -pl ruoyi-admin -am -Dit.test=FlywayMigrationsIT -Dfailsafe.failIfNoSpecifiedTests=false`. Expected: the two new tests FAIL.
- [ ] **Step 6:** Write V145.
- [ ] **Step 7:** Rerun the command. Expected: `FlywayMigrationsIT` passes with 9 tests, 0 skipped.
- [ ] **Step 8:** Add the `docs/DATABASE_DESIGN.md` entry: what V145 creates and retires, the copy rules, the shared-media guard, rollback, and `select count(*) from nad_scholarship where create_by='flyway-V145';` (expect 82) as the post-deploy check.
- [ ] **Step 9:** Run `mvn -B -ntp clean verify`. Expected: BUILD SUCCESS.
