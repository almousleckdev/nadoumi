package com.ruoyi.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nadoumi.common.text.Slugs;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the real {@code db/migration} chain (V1 baseline + the Nadoumi V2..V90
 * migrations) against a throwaway MySQL, both on a fresh database and on one that
 * already carries the RuoYi schema. Auto-skips without Docker so {@code mvn package}
 * still passes locally; CI has a daemon.
 */
@Testcontainers(disabledWithoutDocker = true)
class FlywayMigrationsIT {

    @Container
    private static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withUsername("root")
            .withPassword("test");

    // Failsafe runs after the boot repackage, so "classpath:db/migration" can be
    // shadowed by the fat jar. Point Flyway straight at the source tree.
    private static final String MIGRATIONS = "filesystem:"
            + Paths.get("src/main/resources/db/migration").toAbsolutePath().normalize();

    private DataSource freshSchema(String name) throws Exception {
        try (Connection c = java.sql.DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement s = c.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS `" + name + "`");
            s.execute("CREATE DATABASE `" + name + "` DEFAULT CHARACTER SET utf8mb4");
        }
        var ds = new com.mysql.cj.jdbc.MysqlDataSource();
        ds.setServerName(MYSQL.getHost());
        ds.setPortNumber(MYSQL.getMappedPort(MySQLContainer.MYSQL_PORT));
        ds.setDatabaseName(name);
        ds.setUser(MYSQL.getUsername());
        ds.setPassword(MYSQL.getPassword());
        ds.setAllowPublicKeyRetrieval(true);
        return ds;
    }

    /** Mirrors {@code spring.flyway.*} in application.yml. */
    private FluentConfiguration flyway(DataSource ds) {
        return Flyway.configure()
                .dataSource(ds)
                .locations(MIGRATIONS)
                .failOnMissingLocations(true)
                .baselineOnMigrate(true)
                .baselineVersion("1")
                .baselineDescription("RuoYi + Quartz baseline schema")
                .validateOnMigrate(true)
                .cleanDisabled(true);
    }

    private boolean tableExists(DataSource ds, String table) throws Exception {
        try (Connection c = ds.getConnection();
             ResultSet rs = c.getMetaData().getTables(c.getCatalog(), null, table, new String[] { "TABLE" })) {
            return rs.next();
        }
    }

    private String single(DataSource ds, String sql) throws Exception {
        try (Connection c = ds.getConnection(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    @Test
    void majorBackfill_buildsTheCatalogueFromTypedMajors_mergingSpellings() throws Exception {
        DataSource ds = freshSchema("major_backfill_db");
        flyway(ds).target(MigrationVersion.fromVersion("123")).load().migrate();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("INSERT INTO nad_university (name, slug, country) VALUES ('Fudan', 'fudan', 'CN')");
            st.execute("INSERT INTO nad_program (university_id, name, slug, program_type) SELECT id, 'Business', 'fudan-business', 'BACHELOR' FROM nad_university WHERE slug = 'fudan'");
            st.execute("INSERT INTO nad_program (university_id, name, slug, program_type) SELECT id, 'Tech', 'fudan-tech', 'BACHELOR' FROM nad_university WHERE slug = 'fudan'");
            st.execute("INSERT INTO nad_program_major (program_id, name, name_cn) SELECT id, 'Computer Science', '计算机科学' FROM nad_program WHERE name = 'Tech'");
            st.execute("INSERT INTO nad_program_major (program_id, name) SELECT id, 'computer science' FROM nad_program WHERE name = 'Business'");
            st.execute("INSERT INTO nad_program_major (program_id, name) SELECT id, 'Finance' FROM nad_program WHERE name = 'Business'");
        }

        flyway(ds).load().migrate();

        assertThat(single(ds, "SELECT COUNT(*) FROM nad_major WHERE create_by = 'flyway-V125'")).isEqualTo("2"); // two spellings became one
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_program_major WHERE major_id IS NULL AND program_id IN (SELECT id FROM nad_program WHERE slug LIKE 'fudan-%')")).isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(DISTINCT major_id) FROM nad_program_major")).isEqualTo("2");
    }

    private static final String SPLIT_SOURCE = "scholarship-high-level-postgraduate-program";
    private static final String SPLIT_ROWS = "FROM nad_scholarship s WHERE s.create_by = 'flyway-V145'";

    private String splitRow(DataSource ds, String column, String slugPrefix) throws Exception {
        return single(ds, "SELECT " + column + " FROM nad_scholarship s JOIN nad_scholarship_eligibility e "
                + "ON e.scholarship_id = s.id JOIN nad_scholarship_level_stipend p ON p.scholarship_id = s.id "
                + "WHERE s.slug = '" + slugPrefix + "-csc-high-level-postgraduate-scholarship'");
    }

    private String splitCount(DataSource ds, String condition) throws Exception {
        return single(ds, "SELECT COUNT(*) " + SPLIT_ROWS + " AND (" + condition + ")");
    }

    @Test
    void highLevelScholarship_isSplitPerProgramAndLevel() throws Exception {
        DataSource ds = freshSchema("split_db");
        flyway(ds).target(MigrationVersion.fromVersion("144")).load().migrate();
        String taken = "master-s-in-botany-csc-high-level-postgraduate-scholarship";
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("UPDATE nad_scholarship SET cover_image_url = '/c.jpg', service_fee_amount = 150, "
                    + "service_fee_currency = 'USD', slots = 20, publish_status = 'PUBLISHED' WHERE slug = '" + SPLIT_SOURCE + "'");
            st.execute("INSERT INTO nad_university (name, slug, country) VALUES ('Zzyzx Partner University', 'zzyzx', 'CN')");
            st.execute("INSERT INTO nad_scholarship_internal (scholarship_id, university_id, operational_notes) "
                    + "SELECT s.id, u.id, 'private note' FROM nad_scholarship s, nad_university u "
                    + "WHERE s.slug = '" + SPLIT_SOURCE + "' AND u.slug = 'zzyzx'");
            st.execute("INSERT INTO nad_scholarship (slug, title, country, funding_model) VALUES ('" + taken + "', 'Mine', 'CN', 'FULLY')");
        }

        flyway(ds).target(MigrationVersion.fromVersion("145")).load().migrate();

        assertThat(splitCount(ds, "1 = 1")).isEqualTo("81"); // 82 less the program whose slug was taken
        assertThat(single(ds, "SELECT COUNT(*) " + SPLIT_ROWS + " AND s.title LIKE 'Master''s in %'")).isEqualTo("54");
        assertThat(single(ds, "SELECT COUNT(*) " + SPLIT_ROWS + " AND s.title LIKE 'PhD in %'")).isEqualTo("27");
        for (String child : new String[] { "level", "level_stipend", "field", "document_requirement", "coverage",
                "eligibility", "intake", "category_link", "internal" }) {
            assertThat(single(ds, "SELECT COUNT(*) FROM nad_scholarship_" + child + " x JOIN nad_scholarship s "
                    + "ON s.id = x.scholarship_id WHERE s.slug = '" + taken + "'")).as(child).isEqualTo("0");
        }
        String[][] perRow = { { "level", "1" }, { "level_stipend", "1" }, { "field", "1" },
                { "document_requirement", "11" }, { "coverage", "4" }, { "eligibility", "1" }, { "intake", "1" },
                { "category_link", "3" }, { "internal", "1" } };
        for (String[] expected : perRow) {
            assertThat(splitCount(ds, "(SELECT COUNT(*) FROM nad_scholarship_" + expected[0]
                    + " x WHERE x.scholarship_id = s.id) <> " + expected[1])).as(expected[0]).isEqualTo("0");
        }
        assertThat(splitCount(ds, "NOT EXISTS (SELECT 1 FROM nad_scholarship_internal i JOIN nad_university u "
                + "ON u.id = i.university_id WHERE i.scholarship_id = s.id AND u.slug = 'zzyzx' "
                + "AND i.operational_notes = 'private note')")).isEqualTo("0");
        assertThat(splitCount(ds, "NOT (s.cover_image_url <=> '/c.jpg') OR NOT (s.service_fee_amount <=> 150) "
                + "OR s.publish_status <> 'DRAFT' OR s.status <> 'ACTIVE' OR s.slots IS NOT NULL "
                + "OR s.reference_code IS NOT NULL OR s.published_at IS NOT NULL")).isEqualTo("0");
        assertThat(splitCount(ds, "NOT EXISTS (SELECT 1 FROM nad_scholarship_level l JOIN nad_scholarship_field f "
                + "ON f.scholarship_id = l.scholarship_id AND f.level = l.level AND f.name = s.field "
                + "WHERE l.scholarship_id = s.id AND l.level = IF(s.title LIKE 'PhD%', 'PHD', 'MASTER'))")).isEqualTo("0");

        String master = "master-s-in-silviculture";
        String phd = "phd-in-silviculture";
        assertThat(splitRow(ds, "e.age_max", master)).isEqualTo("35");
        assertThat(splitRow(ds, "p.amount", master)).isEqualTo("3000.00");
        assertThat(splitRow(ds, "e.age_max", phd)).isEqualTo("40");
        assertThat(splitRow(ds, "p.amount", phd)).isEqualTo("3500.00");
        assertThat(splitRow(ds, "s.teaching_language", master)).isEqualTo("BOTH");

        String journalism = "master-s-in-journalism-and-communication";
        assertThat(splitRow(ds, "s.teaching_language", journalism)).isEqualTo("CHINESE");
        assertThat(splitRow(ds, "CONCAT_WS(',', e.ielts_min, e.toefl_min)", journalism)).isEmpty();
        assertThat(splitRow(ds, "CONCAT(s.requirements, e.notes)", journalism)).contains("HSK 4").doesNotContain("IELTS", "TOEFL");
        assertThat(splitCount(ds, "s.teaching_language = 'CHINESE'")).isEqualTo("2");

        String prose = "CONCAT_WS(' ', s.summary, s.benefits, s.requirements, (SELECT GROUP_CONCAT(detail) "
                + "FROM nad_scholarship_coverage v WHERE v.scholarship_id = s.id))";
        assertThat(splitCount(ds, "s.title LIKE 'Master%' AND " + prose + " REGEXP '3,500|1,000|PhD'")).isEqualTo("0");
        assertThat(splitCount(ds, "s.title LIKE 'PhD%' AND " + prose + " REGEXP '3,000 per month|CNY 700|Master''s (applicant|program)'"))
                .isEqualTo("0");
        assertThat(splitCount(ds, "CONCAT_WS(' ', s.slug, s.title, s.summary, s.benefits, s.requirements, s.policy) "
                + "REGEXP 'Zzyzx|Nanjing|Forestry University|NJFU'")).isEqualTo("0");

        try (Connection c = ds.getConnection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT s.slug, s.title " + SPLIT_ROWS)) {
            while (rs.next()) {
                assertThat(rs.getString("slug")).isEqualTo(Slugs.slugify(rs.getString("title")));
            }
        }
        assertThat(single(ds, "SELECT CONCAT(publish_status, '/', status) FROM nad_scholarship WHERE slug = '"
                + SPLIT_SOURCE + "'")).isEqualTo("DRAFT/INACTIVE");
        assertThat(single(ds, "SELECT COUNT(*) FROM v_scholarship_student v JOIN nad_scholarship s ON s.id = v.id "
                + "WHERE s.create_by = 'flyway-V145' OR s.slug = '" + SPLIT_SOURCE + "'")).isEqualTo("0");
    }

    @Test
    void splitMigration_doesNothing_whenSourceIsMissing() throws Exception {
        DataSource ds = freshSchema("split_missing_db");
        flyway(ds).target(MigrationVersion.fromVersion("144")).load().migrate();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("DELETE FROM nad_scholarship WHERE slug = '" + SPLIT_SOURCE + "'");
        }

        flyway(ds).target(MigrationVersion.fromVersion("145")).load().migrate();

        assertThat(splitCount(ds, "1 = 1")).isEqualTo("0");
    }

    private static final String RENAMED_SOURCE = "csc-scholarship-high-level-postgraduate-program";

    /** Levels and fee rules staff chose for every split record: CNY 1,000 to apply, a service fee per level, no labels. */
    private void assertChosenFeesAndNoLabels(DataSource ds, String marker) throws Exception {
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_scholarship s JOIN nad_scholarship_level l ON l.scholarship_id = s.id "
                + "WHERE s.create_by = '" + marker + "' AND (NOT (s.application_fee_amount <=> 1000) "
                + "OR NOT (s.application_fee_currency <=> 'CNY') OR NOT (s.service_fee_currency <=> 'CNY') "
                + "OR NOT (s.service_fee_amount <=> IF(l.level = 'PHD', 7000, 5000)) "
                + "OR s.is_featured OR s.is_recommended OR s.is_hot)")).isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_scholarship WHERE create_by = '" + marker
                + "' AND (policy NOT LIKE '%CNY 1,000%' OR policy LIKE '%CNY 400%')")).isEqualTo("0");
    }

    @Test
    void renamedScholarship_isSplitByV146_withStaffSettingsAndTemplate() throws Exception {
        DataSource ds = freshSchema("renamed_db");
        flyway(ds).target(MigrationVersion.fromVersion("144")).load().migrate();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("UPDATE nad_scholarship SET slug = '" + RENAMED_SOURCE + "', "
                    + "title = 'CSC - Scholarship-High-level Postgraduate Program', cover_image_url = '/c.jpg', "
                    + "application_fee_amount = 1000, service_fee_amount = 6000, service_fee_currency = 'CNY', "
                    + "is_featured = 1, is_recommended = 1, is_hot = 1 WHERE slug = '" + SPLIT_SOURCE + "'");
            st.execute("INSERT INTO nad_scholarship_fee (scholarship_id, kind, amount, currency) SELECT s.id, k.kind, k.amount, 'CNY' "
                    + "FROM nad_scholarship s, (SELECT 'APPLICATION' kind, 400 amount UNION ALL SELECT 'NADOUMI_SERVICE', 6000) k "
                    + "WHERE s.slug = '" + RENAMED_SOURCE + "'");
            st.execute("INSERT INTO nad_media_asset (id, access_class, category, resource_type, delivery_type, public_id, "
                    + "original_filename, content_type, byte_size, uploaded_by, owner_kind, owner_id) VALUES (900, 'PROTECTED', "
                    + "'DOCUMENT_TEMPLATE', 'raw', 'authenticated', 't/900', 'form.pdf', 'application/pdf', 10, 1, 'SCHOLARSHIP', 1)");
            st.execute("INSERT INTO nad_document_template (scope, ref_id, title, file_name, media_id) "
                    + "SELECT 'SCHOLARSHIP', id, 'Study plan', 'form.pdf', 900 FROM nad_scholarship WHERE slug = '" + RENAMED_SOURCE + "'");
        }
        flyway(ds).target(MigrationVersion.fromVersion("145")).load().migrate();
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_scholarship WHERE create_by = 'flyway-V145'")).isEqualTo("0");

        flyway(ds).load().migrate();

        String created = "FROM nad_scholarship s WHERE s.create_by = 'flyway-V146'";
        assertThat(single(ds, "SELECT COUNT(*) " + created)).isEqualTo("82");
        assertChosenFeesAndNoLabels(ds, "flyway-V146");
        assertThat(single(ds, "SELECT COUNT(*) " + created + " AND (publish_status <> 'DRAFT' OR status <> 'ACTIVE' "
                + "OR NOT (cover_image_url <=> '/c.jpg'))")).isEqualTo("0");
        for (String[] expected : new String[][] { { "level", "1" }, { "level_stipend", "1" }, { "field", "1" },
                { "document_requirement", "11" }, { "coverage", "4" }, { "eligibility", "1" }, { "fee", "2" } }) {
            assertThat(single(ds, "SELECT COUNT(*) " + created + " AND (SELECT COUNT(*) FROM nad_scholarship_" + expected[0]
                    + " x WHERE x.scholarship_id = s.id) <> " + expected[1])).as(expected[0]).isEqualTo("0");
        }
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_scholarship_fee f JOIN nad_scholarship s ON s.id = f.scholarship_id "
                + "JOIN nad_scholarship_level l ON l.scholarship_id = s.id WHERE s.create_by = 'flyway-V146' AND f.amount <> "
                + "IF(f.kind = 'APPLICATION', 1000, IF(l.level = 'PHD', 7000, 5000))")).isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(*) " + created + " AND (SELECT COUNT(*) FROM nad_document_template t "
                + "WHERE t.scope = 'SCHOLARSHIP' AND t.ref_id = s.id AND t.media_id = 900) <> 1")).isEqualTo("0");
        assertThat(single(ds, "SELECT CONCAT_WS('/', publish_status, status, service_fee_amount, is_hot) "
                + "FROM nad_scholarship WHERE slug = '" + RENAMED_SOURCE + "'")).isEqualTo("DRAFT/INACTIVE/6000.00/1");
    }

    @Test
    void alreadySplitDatabase_getsNoDuplicates_andPublishedRowsAreLeftAlone() throws Exception {
        DataSource ds = freshSchema("already_split_db");
        flyway(ds).target(MigrationVersion.fromVersion("145")).load().migrate();
        String published = "master-s-in-botany-csc-high-level-postgraduate-scholarship";
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("UPDATE nad_scholarship SET publish_status = 'PUBLISHED', is_hot = 1 WHERE slug = '" + published + "'");
        }

        flyway(ds).load().migrate();

        assertThat(single(ds, "SELECT COUNT(*) FROM nad_scholarship WHERE create_by = 'flyway-V146'")).isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_scholarship WHERE create_by = 'flyway-V145'")).isEqualTo("82");
        assertThat(single(ds, "SELECT CONCAT_WS('/', application_fee_amount, is_hot, IFNULL(service_fee_amount, 'none')) "
                + "FROM nad_scholarship WHERE slug = '" + published + "'")).isEqualTo("400.00/1/none");
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("DELETE FROM nad_scholarship WHERE slug = '" + published + "'");
        }
        assertChosenFeesAndNoLabels(ds, "flyway-V145");
    }

    @Test
    void v146_failsLoudly_whenThereIsNothingToSplit() throws Exception {
        DataSource ds = freshSchema("nothing_to_split_db");
        flyway(ds).target(MigrationVersion.fromVersion("144")).load().migrate();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("DELETE FROM nad_scholarship WHERE slug = '" + SPLIT_SOURCE + "'");
        }

        assertThatThrownBy(() -> flyway(ds).load().migrate()).hasMessageContaining("v146_expected_82_split_scholarships");
    }

    @Test
    void v146_createsNothing_whenItCannotCreateAll82() throws Exception {
        DataSource ds = freshSchema("partial_split_db");
        flyway(ds).target(MigrationVersion.fromVersion("144")).load().migrate();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("UPDATE nad_scholarship SET slug = '" + RENAMED_SOURCE + "' WHERE slug = '" + SPLIT_SOURCE + "'");
            st.execute("INSERT INTO nad_scholarship (slug, title, country, funding_model) VALUES "
                    + "('phd-in-botany-csc-high-level-postgraduate-scholarship', 'Mine', 'CN', 'FULLY')");
        }

        assertThatThrownBy(() -> flyway(ds).load().migrate()).hasMessageContaining("v146_expected_82_split_scholarships");

        assertThat(single(ds, "SELECT COUNT(*) FROM nad_scholarship WHERE create_by = 'flyway-V146'")).isEqualTo("0");
        assertThat(single(ds, "SELECT status FROM nad_scholarship WHERE slug = '" + RENAMED_SOURCE + "'")).isEqualTo("ACTIVE");
    }

    @Test
    void freshDatabase_appliesTheWholeChain() throws Exception {
        DataSource ds = freshSchema("fresh_db");

        int applied = flyway(ds).load().migrate().migrationsExecuted;

        // V1 baseline + V2..V146 (gaps at V12/13/15/69/70/78/84-86 are retired/reserved
        // numbers never written — see database.md; DATABASE_DESIGN.md §6 is authoritative)
        assertThat(applied).isEqualTo(137);
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_wf_definition WHERE status = 'ACTIVE'")).isEqualTo("3");
        assertThat(tableExists(ds, "nad_user_presence")).isTrue();
        // a Cloudinary delivery URL is far longer than RuoYi's stock varchar(100)
        assertThat(single(ds, "SELECT character_maximum_length FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'sys_user' AND column_name = 'avatar'")).isEqualTo("512");
        assertThat(tableExists(ds, "sys_user")).isTrue();
        assertThat(tableExists(ds, "nad_user_applicant_access")).isTrue();
        assertThat(tableExists(ds, "nad_applicant")).isTrue();
        assertThat(tableExists(ds, "nad_applicant_education")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_dict_data WHERE dict_type = 'nad_user_type'")).isEqualTo("4");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:applicant:%'")).isEqualTo("11");
        // V9 — university catalog + its menu/permission set
        assertThat(tableExists(ds, "nad_university")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:university:%'")).isEqualTo("6");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE rm.role_id = 3 AND m.perms LIKE 'nad:university:%'")).isEqualTo("6");
        // V10 — university profile depth
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_university' AND column_name = 'introduction'")).isEqualTo("1");
        assertThat(tableExists(ds, "nad_university_ranking")).isTrue();
        assertThat(tableExists(ds, "nad_university_highlight")).isTrue();
        // V18 — university gallery
        assertThat(tableExists(ds, "nad_university_gallery")).isTrue();
        // V11 — public contact inbox; V14 — split-name + phone + category
        assertThat(tableExists(ds, "nad_contact_inquiry")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_contact_inquiry' AND column_name IN ('first_name','phone','category')"))
                .isEqualTo("3");
        assertThat(single(ds, "SELECT extra FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_user_applicant_access' AND column_name = 'owner_guard'"))
                .isEqualTo("STORED GENERATED");
        // V16 — scholarship aggregate + the student-safe view + the confidential table
        assertThat(tableExists(ds, "nad_scholarship")).isTrue();
        assertThat(tableExists(ds, "nad_scholarship_internal")).isTrue();
        assertThat(tableExists(ds, "nad_scholarship_fee")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.views WHERE table_schema = DATABASE() "
                + "AND table_name = 'v_scholarship_student'")).isEqualTo("1");
        // the view must not project any confidential column
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'v_scholarship_student' "
                + "AND column_name IN ('university_id','partnership_id','operational_notes',"
                + "'confidential_terms','commission_model_json','internal_status')")).isEqualTo("0");
        // V17 — category reference + menu/permission seed
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_scholarship_category")).isEqualTo("12");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:scholarship:%'")).isEqualTo("9");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE rm.role_id = 3 AND m.perms LIKE 'nad:scholarship:%'")).isEqualTo("9");
        // V19 — programme catalog; V20 — its menu/permission seed
        assertThat(tableExists(ds, "nad_program")).isTrue();
        assertThat(tableExists(ds, "nad_program_major")).isTrue();
        assertThat(tableExists(ds, "nad_program_intake")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:program:%'")).isEqualTo("5");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE rm.role_id = 3 AND m.perms LIKE 'nad:program:%'")).isEqualTo("5");
        // V21 — catalog imagery (URL columns), student view exposes hero/cover
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_university' AND column_name IN ('logo_image_url','cover_image_url')"))
                .isEqualTo("2");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'v_scholarship_student' AND column_name IN ('hero_image_url','cover_image_url')"))
                .isEqualTo("2");
        // V22 — stipend per level + accommodation room types + non-degree duration
        assertThat(tableExists(ds, "nad_scholarship_level_stipend")).isTrue();
        assertThat(tableExists(ds, "nad_scholarship_accommodation")).isTrue();
        assertThat(tableExists(ds, "nad_scholarship_stipend")).isFalse();
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_scholarship' AND column_name = 'non_degree_duration'")).isEqualTo("1");
        // V23 — coverage list + study duration + application channel + renewal + requirement flags
        assertThat(tableExists(ds, "nad_scholarship_coverage")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_scholarship' AND column_name IN ('study_duration_months',"
                + "'application_channel','agency_number','renewal_conditions','requires_financial_proof',"
                + "'requires_foundation_year')")).isEqualTo("6");
        // V24 — public slug identifiers for universities + programmes (unique)
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_university' AND column_name = 'slug'")).isEqualTo("1");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_program' AND index_name = 'uk_program_slug'")).isEqualTo("1");
        // V25 — scholarship reference code (unique)
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_scholarship' AND column_name = 'reference_code'")).isEqualTo("1");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_scholarship' AND index_name = 'uk_scholarship_reference'")).isEqualTo("1");
        // V26 — media asset registry + append-only access log
        assertThat(tableExists(ds, "nad_media_asset")).isTrue();
        assertThat(tableExists(ds, "nad_media_access_log")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_media_asset' AND column_name IN ('access_class','public_id')")).isEqualTo("2");
        assertThat(single(ds, "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_media_asset' AND index_name = 'uk_media_provider_public_id'")).isEqualTo("1");
        // V27 — catalog *_media_id FKs + the student view exposes hero/cover media ids
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_university' AND column_name IN ('logo_media_id','banner_media_id')")).isEqualTo("2");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_university_gallery' AND column_name = 'media_id'")).isEqualTo("1");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_scholarship' AND column_name IN ('hero_media_id','cover_media_id')")).isEqualTo("2");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_program' AND column_name = 'image_media_id'")).isEqualTo("1");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'v_scholarship_student' AND column_name = 'hero_media_id'")).isEqualTo("1");
        // the student view still must not leak the confidential university association
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'v_scholarship_student' AND column_name = 'university_id'")).isEqualTo("0");
        // V28 — applicant profile photo media id
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_applicant' AND column_name = 'photo_media_id'")).isEqualTo("1");
        // V56 — onboarding profile fields + the server-side completion record
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_applicant' AND column_name IN ('gender','country_of_origin',"
                + "'country_of_residence','native_language','wechat_id','whatsapp','email_verified_at','onboarded_at')"))
                .isEqualTo("8");
        // V57 — applicant passport data + protected scan
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_applicant' AND column_name IN ('passport_media_id','passport_given_name',"
                + "'passport_family_name','passport_dob','passport_issue_date','passport_expiry_date',"
                + "'passport_read_method','passport_data_edited')")).isEqualTo("8");
        // V58-V62 — education detail, interests, residence, work experience, welcome record
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_applicant_education' AND column_name IN ('country','city','qualification','is_current')"))
                .isEqualTo("4");
        for (String table : new String[] { "nad_applicant_interest", "nad_applicant_interest_choice",
                "nad_applicant_residence", "nad_applicant_work" }) {
            assertThat(tableExists(ds, table)).as(table).isTrue();
        }
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_applicant' AND column_name = 'welcomed_at'")).isEqualTo("1");
        // V29 — media reconciliation Quartz job, seeded paused
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_job "
                + "WHERE invoke_target = 'mediaReconciliationJob.run()'")).isEqualTo("1");
        assertThat(single(ds, "SELECT status FROM sys_job "
                + "WHERE invoke_target = 'mediaReconciliationJob.run()'")).isEqualTo("1");
        // V30 — transactional outbox
        assertThat(tableExists(ds, "nad_outbox_event")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_outbox_event' AND column_name IN ('type','payload_json','next_attempt_at')"))
                .isEqualTo("3");
        assertThat(single(ds, "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics "
                + "WHERE table_schema = DATABASE() AND table_name = 'nad_outbox_event' "
                + "AND index_name = 'idx_outbox_ready'")).isEqualTo("1");
        // V31 — outbox poller Quartz job, seeded active
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_job "
                + "WHERE invoke_target = 'outboxPollerJob.run()'")).isEqualTo("1");
        assertThat(single(ds, "SELECT status FROM sys_job "
                + "WHERE invoke_target = 'outboxPollerJob.run()'")).isEqualTo("0");
        // V32 — notification model
        assertThat(tableExists(ds, "nad_notification")).isTrue();
        assertThat(tableExists(ds, "nad_notification_delivery")).isTrue();
        assertThat(tableExists(ds, "nad_notification_preference")).isTrue();
        assertThat(tableExists(ds, "nad_notification_template")).isTrue();
        assertThat(single(ds, "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics "
                + "WHERE table_schema = DATABASE() AND table_name = 'nad_notification_delivery' "
                + "AND index_name = 'uk_notif_delivery_channel'")).isEqualTo("1");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_notification' AND column_name = 'source_ref'")).isEqualTo("1");
        assertThat(single(ds, "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics "
                + "WHERE table_schema = DATABASE() AND table_name = 'nad_notification' "
                + "AND index_name = 'uk_notif_source'")).isEqualTo("1");
        // V33 — notification menu/permissions + default en templates
        // one C-menu (perms nad:notification:list) + three F-menus
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:notification:%'")).isEqualTo("4");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE rm.role_id = 3 AND m.perms LIKE 'nad:notification:%'")).isEqualTo("4");
        // 4 from V33 + 2 from V37 (TASK_PROGRESS) + 4 from V51 (UNIVERSITY/PROGRAM published)
        // + 2 from V53 (SCHOLARSHIP_DEADLINE_REMINDER) + 6 from V55 (WELCOME,
        // APPLICATION_SUBMITTED, APPLICATION_STATUS_CHANGED, each IN_APP + EMAIL)
        // + 1 from V83 (MESSAGE_POSTED) + 3 from V89 (TICKET_OPENED/ASSIGNED/STATUS_CHANGED)
        // + 2 from V94 (ARTICLE_PUBLISHED, IN_APP + EMAIL)
        // - 4 from V98 (EMAIL templates of the four student-only announcements) + 1 (APPLICATION_RECEIVED IN_APP)
        // + 5 from V111 (PAYMENT_PROOF_SUBMITTED IN_APP; PAYMENT_CONFIRMED and PAYMENT_REJECTED, each IN_APP + EMAIL)
        // - 1 from V113 (the PAYMENT_CONFIRMED EMAIL: the receipt email replaces it)
        // + 2 from V141 (APPLICATION_UPDATE, IN_APP + EMAIL)
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_notification_template WHERE locale = 'en'")).isEqualTo("27");
        // V34 — notification dispatch Quartz job, seeded active
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_job "
                + "WHERE invoke_target = 'notificationDispatchJob.run()'")).isEqualTo("1");
        assertThat(single(ds, "SELECT status FROM sys_job "
                + "WHERE invoke_target = 'notificationDispatchJob.run()'")).isEqualTo("0");
        // V35 — employee (HR) records
        assertThat(tableExists(ds, "nad_employee")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_employee' AND column_name IN ('salary_amount','start_date','position_id')"))
                .isEqualTo("3");
        assertThat(single(ds, "SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics "
                + "WHERE table_schema = DATABASE() AND table_name = 'nad_employee' "
                + "AND index_name = 'uk_employee_user'")).isEqualTo("1");
        // V36 — tasks + append-only event log
        assertThat(tableExists(ds, "nad_task")).isTrue();
        assertThat(tableExists(ds, "nad_task_event")).isTrue();
        // V37 — HR menu/permissions + TASK_PROGRESS templates
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:employee:%'")).isEqualTo("6");
        // 6 from V37 + nad:task:progress from V49
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:task:%'")).isEqualTo("7");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE rm.role_id = 3 AND (m.perms LIKE 'nad:employee:%' OR m.perms LIKE 'nad:task:%')")).isEqualTo("13");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_notification_template WHERE type = 'TASK_PROGRESS'")).isEqualTo("2");
        // V38 — finance
        assertThat(tableExists(ds, "nad_expense")).isTrue();
        assertThat(tableExists(ds, "nad_revenue")).isTrue();
        assertThat(tableExists(ds, "nad_expense_category")).isTrue();
        // V39 — categories + finance menu/permissions
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_expense_category")).isEqualTo("9");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:expense:%'")).isEqualTo("6");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:revenue:%'")).isEqualTo("5");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE rm.role_id = 3 AND (m.perms LIKE 'nad:finance:%' OR m.perms LIKE 'nad:expense:%' "
                + "OR m.perms LIKE 'nad:revenue:%')")).isEqualTo("12");

        // V40 — editable CNY->USD display rate
        assertThat(single(ds, "SELECT config_value FROM sys_config WHERE config_key = 'nadoumi.fx.cny_usd'"))
                .isEqualTo("0.1381");
        // V41 — confidential scholarship -> programme link
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_scholarship_internal' AND column_name = 'program_id'")).isEqualTo("1");
        // V42 — baseline "staff" role for rank-and-file employees (re-scoped by V49)
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role WHERE role_key = 'staff'")).isEqualTo("1");
        // V49 revoked staff's system:post:* / system:role:list / system:dept:* / nad:task:add|edit
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "JOIN sys_role r ON r.role_id = rm.role_id "
                + "WHERE r.role_key = 'staff' AND m.perms LIKE 'system:post:%'")).isEqualTo("0");
        // V43 — academic departments + programme term length
        assertThat(tableExists(ds, "nad_department")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_program_major' AND column_name = 'department_id'")).isEqualTo("1");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_program' AND column_name = 'term_length'")).isEqualTo("1");
        // V44 — nad:department:* perms under the Universities menu
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms LIKE 'nad:department:%'")).isEqualTo("4");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE rm.role_id = 3 AND m.perms LIKE 'nad:department:%'")).isEqualTo("4");
        // V45 — read-only payroll menu + perm
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms = 'nad:payroll:view'")).isEqualTo("1");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE rm.role_id = 3 AND m.perms = 'nad:payroll:view'")).isEqualTo("1");
        // V46 — university reference code + internal partner flag
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_university' AND column_name IN ('reference_code','partner_status')"))
                .isEqualTo("2");
        // V47 — structured employee emergency contact
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_employee' AND column_name IN "
                + "('emergency_contact_relationship','emergency_contact_phone','emergency_contact_email')")).isEqualTo("3");
        // V48 — multi-level programmes
        assertThat(tableExists(ds, "nad_program_level")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_program_major' AND column_name = 'level'")).isEqualTo("1");
        // V49 — staff role re-scoped: new nad:task:progress perm; staff keeps only task view + progress
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_menu WHERE perms = 'nad:task:progress'")).isEqualTo("1");
        // still denied after V49/V50: role admin, adding depts/posts, editing/creating tasks
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_role r ON r.role_id = rm.role_id "
                + "JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE r.role_key = 'staff' AND m.perms IN "
                + "('system:role:list','system:dept:add','system:dept:edit','system:dept:remove','system:post:list',"
                + "'nad:task:add','nad:task:edit','nad:university:remove','nad:program:remove','nad:scholarship:remove',"
                + "'nad:applicant:edit','nad:applicant:archive','nad:scholarship:publish')")).isEqualTo("0");
        // V50 — staff can now read the catalog and add / edit (not delete) universities / programmes / scholarships
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_role r ON r.role_id = rm.role_id "
                + "JOIN sys_menu m ON m.menu_id = rm.menu_id "
                + "WHERE r.role_key = 'staff' AND m.perms IN "
                + "('nad:applicant:list','nad:university:list','nad:university:create','nad:university:edit',"
                + "'nad:program:create','nad:scholarship:create','system:user:list','system:dept:list')")).isEqualTo("8");
        // V51 — catalog-published notification templates (V98 dropped their EMAIL rows: in-app only)
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_notification_template "
                + "WHERE type IN ('UNIVERSITY_PUBLISHED','PROGRAM_PUBLISHED')")).isEqualTo("2");
        // V52 — public Partners showcase flag (separate from the confidential partner_status)
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_university' AND column_name = 'public_partner'")).isEqualTo("1");
        // V53 — scholarship deadline reminders (table + 2 templates + daily Quartz job)
        assertThat(tableExists(ds, "nad_scholarship_deadline_reminder")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_notification_template "
                + "WHERE type = 'SCHOLARSHIP_DEADLINE_REMINDER'")).isEqualTo("2");
        assertThat(single(ds, "SELECT status FROM sys_job "
                + "WHERE invoke_target = 'scholarshipDeadlineReminderJob.run()'")).isEqualTo("0");

        // V54 — university catalog import (22 China universities as DRAFT / PROSPECT)
        // V90 — second catalog import (48 more China institutions, same convention).
        // Both use create_by='import', so these counts are the combined total.
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_university WHERE create_by = 'import'")).isEqualTo("70");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_university "
                + "WHERE create_by = 'import' AND (publish_status <> 'DRAFT' OR partner_status <> 'PROSPECT')")).isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(DISTINCT reference_code) FROM nad_university WHERE create_by = 'import'")).isEqualTo("70");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_university_highlight h "
                + "JOIN nad_university u ON u.id = h.university_id AND u.create_by = 'import'")).isEqualTo("1390");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_university_ranking r "
                + "JOIN nad_university u ON u.id = r.university_id AND u.create_by = 'import'")).isEqualTo("116");
        // V107 — every university's website is the Nadoumi site; rankings come from U.S. News only for the enriched ones
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_university WHERE website <> 'https://nadoumi.com/' OR website IS NULL"))
                .isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_university_ranking WHERE source LIKE 'US News%' AND note LIKE '%2026-2027%'")).isEqualTo("53");
        // V90 spot-checks: a couple of the new rows exist with the expected identity
        assertThat(single(ds, "SELECT type FROM nad_university WHERE name = 'Wuhan University' AND country = 'CN'"))
                .isEqualTo("PUBLIC");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_university WHERE name = 'Wenzhou-Kean University' AND country = 'CN'"))
                .isEqualTo("1");

        // V5 — RuoYi demo data replaced by the Nadoumi baseline
        assertThat(single(ds, "SELECT user_type FROM sys_user WHERE user_name = 'almousleck'")).isEqualTo("00");
        assertThat(single(ds, "SELECT status FROM sys_user WHERE user_id = 1")).isEqualTo("1");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_user WHERE user_id = 2")).isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_dept WHERE dept_id BETWEEN 101 AND 109")).isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_job WHERE job_id IN (1,2,3)")).isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role WHERE role_key = 'nadoumi_super_admin'")).isEqualTo("1");

        // V139 — a starting organisation: departments under the root and posts with generated codes
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_dept WHERE parent_id = 100 AND create_by = 'flyway-V139'")).isEqualTo("6");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_post WHERE create_by = 'flyway-V139' AND post_code REGEXP '^NA[0-9]{10}$'")).isEqualTo("9");

        // V7 — email-first student identity
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'sys_user' AND column_name = 'email_verified'")).isEqualTo("1");
        // V8 — the RuoYi initial-password nag is off
        assertThat(single(ds, "SELECT config_value FROM sys_config WHERE config_key = 'sys.account.initPasswordModify'"))
                .isEqualTo("0");
    }

    @Test
    void duplicateActiveUserNames_areRenamedThenForbidden_butSoftDeletedNamesCanBeReused() throws Exception {
        DataSource ds = freshSchema("dup_username_db");
        flyway(ds).target(MigrationVersion.fromVersion("135")).load().migrate();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("INSERT INTO sys_user (user_id, user_name, nick_name, login_date) VALUES (9001, 'twin', 'Twin A', NULL)");
            st.execute("INSERT INTO sys_user (user_id, user_name, nick_name, login_date) VALUES (9002, 'twin', 'Twin B', '2026-10-01 10:00:00')");
            st.execute("INSERT INTO sys_user (user_id, user_name, nick_name, login_date) VALUES (9003, 'twin', 'Twin C', '2026-09-01 10:00:00')");
            st.execute("INSERT INTO sys_user (user_id, user_name, nick_name) VALUES (9004, 'solo', 'Solo')");
        }

        flyway(ds).load().migrate();

        // the most recent login keeps the name; the others stay active under a unique name and remember the old one
        assertThat(single(ds, "SELECT user_id FROM sys_user WHERE user_name = 'twin'")).isEqualTo("9002");
        assertThat(single(ds, "SELECT user_name FROM sys_user WHERE user_id = 9001")).isEqualTo("twin_9001");
        assertThat(single(ds, "SELECT user_name FROM sys_user WHERE user_id = 9003")).isEqualTo("twin_9003");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_user WHERE user_id IN (9001, 9003) AND del_flag = '0' AND remark LIKE '%original name: twin'")).isEqualTo("2");
        assertThat(single(ds, "SELECT del_flag FROM sys_user WHERE user_id = 9004")).isEqualTo("0");
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            // a second active row is refused by the database
            assertThatThrownBy(() -> st.execute("INSERT INTO sys_user (user_name, nick_name) VALUES ('Twin', 'Twin D')"))
                    .hasMessageContaining("Duplicate entry");
            // a name freed by a soft delete can be used again
            st.execute("UPDATE sys_user SET del_flag = '2' WHERE user_id = 9004");
            st.execute("INSERT INTO sys_user (user_name, nick_name) VALUES ('solo', 'Solo again')");
        }
    }

    @Test
    void existingRuoYiDatabase_isBaselinedThenGetsOnlyTheNadoumiMigrations() throws Exception {
        DataSource ds = freshSchema("existing_db");

        // simulate a pre-existing, never-Flyway-managed RuoYi database
        flyway(ds).target(MigrationVersion.fromVersion("1")).load().migrate();
        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            s.execute("DROP TABLE flyway_schema_history");
        }

        int applied = flyway(ds).load().migrate().migrationsExecuted;

        assertThat(applied).isEqualTo(136); // V2..V146, same gaps as above
        assertThat(single(ds, "SELECT type FROM flyway_schema_history WHERE version = '1'")).isEqualTo("BASELINE");
        assertThat(tableExists(ds, "nad_applicant")).isTrue();
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_role WHERE role_key IN ('ops_manager','case_officer')"))
                .isEqualTo("2");
        assertThat(single(ds, "SELECT COUNT(*) FROM sys_user WHERE user_name = 'almousleck'")).isEqualTo("1");
    }

    @Test
    void articlePublicId_isBackfilledUniquelyForExistingRowsAndDefaultedForNewOnes() throws Exception {
        DataSource ds = freshSchema("article_public_id_db");
        flyway(ds).target(MigrationVersion.fromVersion("94")).load().migrate();
        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            for (int i = 1; i <= 3; i++) {
                s.execute("INSERT INTO nad_article (slug, title, body_md, author_id) VALUES ('a" + i + "', 'T" + i + "', 'b', 1)");
            }
        }

        flyway(ds).load().migrate();

        assertThat(single(ds, "SELECT COUNT(DISTINCT public_id) FROM nad_article")).isEqualTo("3");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_article WHERE public_id REGEXP "
                + "'^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'")).isEqualTo("3");
        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            // an insert that names no public_id (as the old application code did) still gets a unique one
            s.execute("INSERT INTO nad_article (slug, title, body_md, author_id) VALUES ('a4', 'T4', 'b', 1)");
        }
        assertThat(single(ds, "SELECT COUNT(DISTINCT public_id) FROM nad_article")).isEqualTo("4");
        assertThat(single(ds, "SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() "
                + "AND table_name = 'nad_article' AND index_name = 'uk_nad_article_public_id' AND non_unique = 0"))
                .isEqualTo("1");
    }

    @Test
    void articleLikes_areOnePerUserAndCascadeWithTheirArticleAndComment() throws Exception {
        DataSource ds = freshSchema("article_likes_db");
        flyway(ds).load().migrate();
        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            s.execute("INSERT INTO nad_article (slug, title, body_md, author_id) VALUES ('a', 'T', 'b', 1)");
            s.execute("INSERT INTO nad_article_comment (article_id, author_id, body, create_time) "
                    + "SELECT id, 1, 'hi', now() FROM nad_article WHERE slug = 'a'");
            s.execute("INSERT INTO nad_article_like (article_id, user_id, create_time) "
                    + "SELECT id, 7, now() FROM nad_article WHERE slug = 'a'");
            s.execute("INSERT INTO nad_article_comment_like (comment_id, user_id, create_time) "
                    + "SELECT id, 7, now() FROM nad_article_comment");

            assertThatThrownBy(() -> s.execute("INSERT INTO nad_article_like (article_id, user_id, create_time) "
                    + "SELECT id, 7, now() FROM nad_article WHERE slug = 'a'"))
                    .isInstanceOf(SQLIntegrityConstraintViolationException.class);

            s.execute("DELETE FROM nad_article WHERE slug = 'a'");
        }
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_article_like")).isEqualTo("0");
        assertThat(single(ds, "SELECT COUNT(*) FROM nad_article_comment_like")).isEqualTo("0");
    }

    @Test
    void ownerGuard_rejectsASecondActiveOwnerForTheSameApplicant() throws Exception {
        DataSource ds = freshSchema("guard_db");
        flyway(ds).load().migrate();

        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            s.execute("INSERT INTO nad_applicant (given_name, family_name) VALUES ('Test', 'Owner')");
            long applicantId;
            try (ResultSet rs = s.executeQuery("SELECT LAST_INSERT_ID()")) {
                rs.next();
                applicantId = rs.getLong(1);
            }
            s.execute("INSERT INTO nad_user_applicant_access (user_id, applicant_id, access_role, status) "
                    + "VALUES (1, " + applicantId + ", 'OWNER', 'ACTIVE')");

            assertThatThrownBy(() -> s.execute(
                    "INSERT INTO nad_user_applicant_access (user_id, applicant_id, access_role, status) "
                            + "VALUES (2, " + applicantId + ", 'OWNER', 'ACTIVE')"))
                    .isInstanceOf(SQLException.class)
                    .satisfies(e -> assertThat(e).isInstanceOfAny(
                            SQLIntegrityConstraintViolationException.class, SQLException.class));
        }
    }
}
