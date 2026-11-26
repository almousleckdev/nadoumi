-- Content split: one DRAFT scholarship per program and degree level, replacing the combined entry seeded by V144.
--
-- Each new row copies the combined row and its child rows as they stand when this runs, so staff edits (images,
-- flags, fees, application settings, policy text, the confidential linkage) carry over. Only what differs by level
-- or teaching language is rewritten here. Available places are not copied: they would be counted once per row.
-- The linkage is copied row to row; no text, slug or value below names an institution (docs/SECURITY.md).
--
-- A program whose slug already exists is skipped. create_by = 'flyway-V145' gates every child insert, so a
-- pre-existing row is never touched. Without the combined row nothing is created. The combined row is retired
-- (DRAFT + INACTIVE), never deleted.
--
-- manual rollback (the delete is refused by fk_app_scholarship once applications reference a new row):
--   delete from nad_scholarship where create_by = 'flyway-V145';
--   update nad_scholarship set status = 'ACTIVE' where slug = 'scholarship-high-level-postgraduate-program';

set @src := (select id from nad_scholarship where slug = 'scholarship-high-level-postgraduate-program');

create temporary table tmp_split_program (
  sort_order int          not null auto_increment,
  level      varchar(16)  not null,
  name       varchar(120) not null,
  language   varchar(16)  not null,
  title      varchar(200)     null,
  slug       varchar(160)     null,
  primary key (sort_order),
  unique key uk_tmp_split (level, name)
) engine=innodb default charset=utf8mb4;

insert into tmp_split_program (level, name, language) values
  ('MASTER', 'Forest Genetics and Tree Breeding', 'BOTH'),
  ('MASTER', 'Silviculture', 'BOTH'),
  ('MASTER', 'Forest Protection', 'BOTH'),
  ('MASTER', 'Forest Management', 'BOTH'),
  ('MASTER', 'Wildlife Protection and Utilization', 'BOTH'),
  ('MASTER', 'Ornamental Plants and Horticulture Science', 'BOTH'),
  ('MASTER', 'Water and Soil Conservation and Desertification Control', 'BOTH'),
  ('MASTER', 'Carbon Neutrality Science and Technology', 'BOTH'),
  ('MASTER', 'Smart Forestry', 'BOTH'),
  ('MASTER', 'Materials Science and Engineering', 'BOTH'),
  ('MASTER', 'Power Engineering and Engineering Thermal Physics', 'BOTH'),
  ('MASTER', 'Wood Science and Technology', 'BOTH'),
  ('MASTER', 'Chemical Engineering', 'BOTH'),
  ('MASTER', 'Chemical Technology', 'BOTH'),
  ('MASTER', 'Bio-chemical Engineering', 'BOTH'),
  ('MASTER', 'Applied Chemistry', 'BOTH'),
  ('MASTER', 'Chemical Processing Engineering of Forest Products', 'BOTH'),
  ('MASTER', 'Biomass Energy Science and Engineering', 'BOTH'),
  ('MASTER', 'Mechanical Engineering', 'BOTH'),
  ('MASTER', 'Control Science and Engineering', 'BOTH'),
  ('MASTER', 'Forest Engineering', 'BOTH'),
  ('MASTER', 'Rock and Soil Engineering', 'BOTH'),
  ('MASTER', 'Structural Engineering', 'BOTH'),
  ('MASTER', 'Municipal Engineering', 'BOTH'),
  ('MASTER', 'Disaster Prevention and Reduction Engineering', 'BOTH'),
  ('MASTER', 'Bridge and Tunnel Engineering', 'BOTH'),
  ('MASTER', 'Surveying and Mapping', 'BOTH'),
  ('MASTER', 'Road and Rail Engineering', 'BOTH'),
  ('MASTER', 'Civil Engineering Construction and Management', 'BOTH'),
  ('MASTER', 'Applied Economics', 'BOTH'),
  ('MASTER', 'Management Science and Engineering', 'BOTH'),
  ('MASTER', 'Business Administration', 'BOTH'),
  ('MASTER', 'Agricultural and Forestry Economics and Management', 'BOTH'),
  ('MASTER', 'Journalism and Communication', 'CHINESE'),
  ('MASTER', 'International Chinese Language Education', 'CHINESE'),
  ('MASTER', 'Electronic Science and Technology', 'BOTH'),
  ('MASTER', 'Computer Science and Technology', 'BOTH'),
  ('MASTER', 'Urban and Rural Planning', 'BOTH'),
  ('MASTER', 'Chemistry', 'BOTH'),
  ('MASTER', 'Design Science', 'BOTH'),
  ('MASTER', 'Furniture Design and Engineering', 'BOTH'),
  ('MASTER', 'Food Science and Engineering', 'BOTH'),
  ('MASTER', 'Fermentation Engineering', 'BOTH'),
  ('MASTER', 'Pulp and Paper-making Technology', 'BOTH'),
  ('MASTER', 'Printing and Packing Engineering', 'BOTH'),
  ('MASTER', 'Traffic Information Engineering and Control', 'BOTH'),
  ('MASTER', 'Transportation Planning and Management', 'BOTH'),
  ('MASTER', 'Vehicle Application Engineering', 'BOTH'),
  ('MASTER', 'Ecology', 'BOTH'),
  ('MASTER', 'Environmental Science', 'BOTH'),
  ('MASTER', 'Environmental Engineering', 'BOTH'),
  ('MASTER', 'Bio-chemistry and Molecular Biology', 'BOTH'),
  ('MASTER', 'Botany', 'BOTH'),
  ('MASTER', 'Zoology', 'BOTH'),
  ('MASTER', 'Microbiology', 'BOTH'),
  ('PHD', 'Forest Genetics and Tree Breeding', 'BOTH'),
  ('PHD', 'Silviculture', 'BOTH'),
  ('PHD', 'Forest Protection', 'BOTH'),
  ('PHD', 'Forest Management', 'BOTH'),
  ('PHD', 'Wildlife Protection and Utilization', 'BOTH'),
  ('PHD', 'Ornamental Plants and Horticulture Science', 'BOTH'),
  ('PHD', 'Water and Soil Conservation and Desertification Control', 'BOTH'),
  ('PHD', 'Carbon Neutrality Science and Technology', 'BOTH'),
  ('PHD', 'Smart Forestry', 'BOTH'),
  ('PHD', 'Wood Science and Technology', 'BOTH'),
  ('PHD', 'Chemical Processing Engineering of Forest Products', 'BOTH'),
  ('PHD', 'Biomass Energy Science and Engineering', 'BOTH'),
  ('PHD', 'Mechanical Engineering', 'BOTH'),
  ('PHD', 'Forest Engineering', 'BOTH'),
  ('PHD', 'Civil Engineering', 'BOTH'),
  ('PHD', 'Agricultural and Forestry Economics and Management', 'BOTH'),
  ('PHD', 'Design Science', 'BOTH'),
  ('PHD', 'Urban and Rural Planning', 'BOTH'),
  ('PHD', 'Furniture Design and Engineering', 'BOTH'),
  ('PHD', 'Fermentation Engineering', 'BOTH'),
  ('PHD', 'Pulp and Paper-making Technology', 'BOTH'),
  ('PHD', 'Printing and Packing Engineering', 'BOTH'),
  ('PHD', 'Ecology', 'BOTH'),
  ('PHD', 'Bio-chemistry and Molecular Biology', 'BOTH'),
  ('PHD', 'Botany', 'BOTH'),
  ('PHD', 'Zoology', 'BOTH'),
  ('PHD', 'Microbiology', 'BOTH');

update tmp_split_program
set title = concat(if(level = 'MASTER', 'Master''s in ', 'PhD in '), name, ' (CSC High-level Postgraduate Scholarship)');

-- the same result as Slugs.slugify for these ASCII titles, so a later staff save keeps the URL
update tmp_split_program
set slug = trim(both '-' from regexp_replace(lower(title), '[^a-z0-9]+', '-'));

insert into nad_scholarship (
  slug, title, summary, country, province, city, field, teaching_language, funding_model, has_stipend, deadline,
  benefits,
  requirements,
  policy, renewal_conditions, requires_financial_proof, requires_foundation_year, non_degree_duration,
  study_duration_months, application_channel, agency_number, application_fee_amount, application_fee_currency,
  service_fee_amount, service_fee_currency, is_featured, is_recommended, is_hot, publish_status, status,
  workflow_definition_code, remark, hero_image_url, cover_image_url, hero_media_id, cover_media_id,
  create_by, create_time, update_by, update_time)
select
  t.slug, t.title,
  concat('Fully funded Chinese Government Scholarship for ', if(t.level = 'MASTER', 'a Master''s in ', 'a PhD in '),
    t.name, ', starting in the 2027/2028 academic year (Type B, high-level postgraduate program).'),
  o.country, o.province, o.city, t.name, t.language, o.funding_model, o.has_stipend, o.deadline,
  concat_ws('\n',
    'Tuition waiver.',
    concat('Accommodation: free on-campus dormitory. Students living off campus receive an accommodation subsidy of CNY ',
      if(t.level = 'MASTER', '700', '1,000'), ' per month.'),
    concat('Monthly stipend: CNY ', if(t.level = 'MASTER', '3,000', '3,500'), '.'),
    'Comprehensive medical insurance: CNY 800 per year.',
    'International travel expenses are paid by the student.'),
  concat_ws('\n',
    'Applicant: a citizen of a country other than the People''s Republic of China with a valid ID document.',
    if(t.level = 'MASTER', 'Education: a bachelor''s degree in a related major.',
      'Education: a master''s degree in a related major.'),
    'Academic: excellent academic performance and the requirements of the chosen major.',
    concat('Health and age: good mental and physical health; no more than ', if(t.level = 'MASTER', '35', '40'),
      ' years old.'),
    'Language, Chinese-taught study: HSK 4 with a total score of at least 200 and no sub-score below 60.',
    if(t.language = 'CHINESE', null,
      'Language, English-taught study: IELTS 6.0 or above with no sub-score below 6, or TOEFL 80 or above, or proof of an English-taught previous degree. Native English speakers do not need an English proficiency certificate.'),
    'The application must be complete, and the applicant must not hold a scholarship from another scholarship committee for the 2027/2028 academic year.'),
  o.policy, o.renewal_conditions, o.requires_financial_proof, o.requires_foundation_year, o.non_degree_duration,
  o.study_duration_months, o.application_channel, o.agency_number, o.application_fee_amount, o.application_fee_currency,
  o.service_fee_amount, o.service_fee_currency, o.is_featured, o.is_recommended, o.is_hot, 'DRAFT', 'ACTIVE',
  o.workflow_definition_code, o.remark, o.hero_image_url, o.cover_image_url, o.hero_media_id, o.cover_media_id,
  'flyway-V145', utc_timestamp(), 'flyway-V145', utc_timestamp()
from tmp_split_program t
join nad_scholarship o on o.id = @src
where not exists (select 1 from nad_scholarship x where x.slug = t.slug)
order by t.sort_order;

create temporary table tmp_split_new (
  scholarship_id bigint       not null,
  level          varchar(16)  not null,
  name           varchar(120) not null,
  language       varchar(16)  not null,
  primary key (scholarship_id)
) engine=innodb default charset=utf8mb4;

insert into tmp_split_new
select s.id, t.level, t.name, t.language
from tmp_split_program t
join nad_scholarship s on s.slug = t.slug and s.create_by = 'flyway-V145';

insert into nad_scholarship_level (scholarship_id, level)
select n.scholarship_id, n.level from tmp_split_new n;

insert into nad_scholarship_field (scholarship_id, level, name, sort_order)
select n.scholarship_id, n.level, n.name, 0 from tmp_split_new n;

insert into nad_scholarship_level_stipend (scholarship_id, level, amount, currency, frequency, duration_months, conditions)
select n.scholarship_id, x.level, x.amount, x.currency, x.frequency, x.duration_months, x.conditions
from tmp_split_new n
join nad_scholarship_level_stipend x on x.scholarship_id = @src and x.level = n.level;

insert into nad_scholarship_category_link (scholarship_id, category_id)
select n.scholarship_id, x.category_id
from tmp_split_new n join nad_scholarship_category_link x on x.scholarship_id = @src;

insert into nad_scholarship_intake (scholarship_id, term, application_open, application_close, sort_order)
select n.scholarship_id, x.term, x.application_open, x.application_close, x.sort_order
from tmp_split_new n join nad_scholarship_intake x on x.scholarship_id = @src;

insert into nad_scholarship_eligibility (
  scholarship_id, age_min, age_max, nationality_scope, accepted_countries, in_china, gpa_min, ielts_min, toefl_min,
  duolingo_min, hsk_min, csca_min, notes)
select n.scholarship_id, x.age_min, if(n.level = 'MASTER', 35, 40), x.nationality_scope, x.accepted_countries,
  x.in_china, x.gpa_min,
  if(n.language = 'CHINESE', null, x.ielts_min),
  if(n.language = 'CHINESE', null, x.toefl_min),
  if(n.language = 'CHINESE', null, x.duolingo_min),
  x.hsk_min, x.csca_min,
  concat(
    'HSK 4 needs a total of at least 200 with no sub-score below 60',
    if(n.language = 'CHINESE', '.',
      ' (Chinese-taught study). IELTS 6.0 needs no sub-score below 6 (English-taught study); an English-taught previous degree is also accepted, and native English speakers are exempt.'),
    ' Applicants must not be citizens of the People''s Republic of China.')
from tmp_split_new n join nad_scholarship_eligibility x on x.scholarship_id = @src;

insert into nad_scholarship_fee (scholarship_id, kind, amount, currency, note, sort_order)
select n.scholarship_id, x.kind, x.amount, x.currency, x.note, x.sort_order
from tmp_split_new n join nad_scholarship_fee x on x.scholarship_id = @src;

insert into nad_scholarship_accommodation (scholarship_id, room_type, amount, currency, note, sort_order)
select n.scholarship_id, x.room_type, x.amount, x.currency, x.note, x.sort_order
from tmp_split_new n join nad_scholarship_accommodation x on x.scholarship_id = @src;

insert into nad_scholarship_coverage (scholarship_id, kind, detail, sort_order)
select n.scholarship_id, x.kind,
  case x.kind
    when 'ACCOMMODATION' then concat('Free on-campus dormitory; off-campus subsidy of CNY ',
      if(n.level = 'MASTER', '700', '1,000'), ' per month')
    when 'STIPEND' then concat('CNY ', if(n.level = 'MASTER', '3,000', '3,500'), ' per month')
    else x.detail
  end,
  x.sort_order
from tmp_split_new n join nad_scholarship_coverage x on x.scholarship_id = @src;

insert into nad_scholarship_document_requirement (scholarship_id, doc_type, mandatory, note, applies_when, sort_order)
select n.scholarship_id, x.doc_type, x.mandatory,
  case
    when x.doc_type = 'STUDY_PLAN' then concat('At least 3,000 characters or words, in Chinese or English.',
      if(n.level = 'PHD', ' It must be signed by your Chinese supervisor.', ''))
    when x.doc_type = 'LANGUAGE_TEST_REPORT' and n.language = 'CHINESE'
      then 'Clear scan of your HSK 4 or above certificate (total at least 200, no sub-score below 60).'
    else x.note
  end,
  x.applies_when, x.sort_order
from tmp_split_new n join nad_scholarship_document_requirement x on x.scholarship_id = @src;

-- CONFIDENTIAL: staff-only linkage, copied without ever being read into a literal
insert into nad_scholarship_internal (
  scholarship_id, university_id, program_id, partnership_id, internal_status, operational_notes, confidential_terms,
  commission_model_json, create_by, create_time, update_by, update_time)
select n.scholarship_id, x.university_id, x.program_id, x.partnership_id, x.internal_status, x.operational_notes,
  x.confidential_terms, x.commission_model_json, 'flyway-V145', utc_timestamp(), 'flyway-V145', utc_timestamp()
from tmp_split_new n join nad_scholarship_internal x on x.scholarship_id = @src;

set @created := (select count(*) from tmp_split_new);

update nad_scholarship
set publish_status = 'DRAFT', status = 'INACTIVE', update_by = 'flyway-V145', update_time = utc_timestamp()
where id = @src and @created > 0;

drop temporary table tmp_split_new;
drop temporary table tmp_split_program;
