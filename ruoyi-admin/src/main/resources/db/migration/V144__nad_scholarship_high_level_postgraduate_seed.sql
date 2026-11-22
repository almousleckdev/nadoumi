-- Content seed: the "Scholarship-High-level Postgraduate Program" catalogue entry, created as a DRAFT.
--
-- Staff finish it in the admin dashboard (images, featured flags, agency details, linkage) and publish it there.
-- Nothing here publishes it. The scholarship carries no partner university: no nad_scholarship_internal row is
-- created and no text, slug or field below names the institution. The partner link is added by staff through the
-- confidential linkage endpoint only (docs/SECURITY.md, scholarship confidentiality).
--
-- Idempotent: if the slug already exists nothing is inserted (@fresh = 0 gates every statement).
--
-- manual rollback:
--   delete from nad_scholarship where slug = 'scholarship-high-level-postgraduate-program';
--   (child tables are removed by ON DELETE CASCADE)

set @slug := 'scholarship-high-level-postgraduate-program';
set @fresh := if(exists (select 1 from nad_scholarship where slug = @slug), 0, 1);

insert into nad_scholarship (
  slug, title, summary, country, field, teaching_language, funding_model, has_stipend, deadline,
  benefits, requirements, policy, renewal_conditions,
  application_fee_amount, application_fee_currency,
  publish_status, status, create_by, create_time, update_by, update_time)
select
  @slug,
  'Scholarship-High-level Postgraduate Program',
  'A full-time, fully funded Chinese Government Scholarship for outstanding international students who want to study for a Master''s or PhD degree in China. The program starts in the 2027/2028 academic year (Type B, high-level postgraduate program).',
  'CN',
  'Forest Genetics and Tree Breeding, Silviculture, Forest Protection, Forest Management',
  'BOTH', 'FULLY', 1, '2027-02-21',
  'Tuition waiver.
Accommodation: free on-campus dormitory. Students living off campus receive an accommodation subsidy of CNY 700 per month (Master) or CNY 1,000 per month (PhD).
Monthly stipend: CNY 3,000 for Master students and CNY 3,500 for PhD students.
Comprehensive medical insurance: CNY 800 per year.
International travel expenses are paid by the student.',
  'Applicant: a citizen of a country other than the People''s Republic of China with a valid ID document.
Education: a Master''s applicant holds a bachelor''s degree in a related major; a PhD applicant holds a master''s degree in a related major.
Academic: excellent academic performance and the requirements of the chosen major.
Health and age: good mental and physical health; no more than 35 years old for a Master''s program and no more than 40 for a PhD program.
Language, Chinese-taught programs: HSK 4 with a total score of at least 200 and no sub-score below 60.
Language, English-taught programs: IELTS 6.0 or above with no sub-score below 6, or TOEFL 80 or above, or proof of an English-taught previous degree. Native English speakers do not need an English proficiency certificate.
The application must be complete, and the applicant must not hold a scholarship from another scholarship committee for the 2027/2028 academic year.',
  'Application procedure:
1. Choose a suitable degree program.
2. Find a supervisor in the field who can give a provisional acceptance letter.
3. Register and apply in the host institution''s online application system.
4. Pay the application fee of CNY 400 and upload the receipt. Write your name, application number and passport number in the remark area of the bank transfer. The fee is non-refundable once sent.
5. The institution reviews the documents and the colleges review the academic side. Qualified applicants are notified.
6. Qualified applicants fill in the Chinese Government Scholarship application form online at campuschina.org (type B) and submit the required documents and the pre-admission notice.
7. The institution sends the list of recommended candidates and their documents to the China Scholarship Council.
8. The China Scholarship Council verifies the qualification and academic performance of the candidates and decides who is admitted, then tells the institution, which notifies the applicants.

Reminders: uploaded documents must be clear, authentic and valid; use a professional scanner. The applicant bears the consequences of unclear or unreadable uploads. Watch the application system and your contact email, and reply or submit materials on time; the applicant bears the consequences of missed requests.',
  null,
  400.00, 'CNY',
  'DRAFT', 'ACTIVE', 'system', utc_timestamp(), 'system', utc_timestamp()
from dual
where @fresh = 1;

set @sid := (select id from nad_scholarship where slug = @slug);

insert into nad_scholarship_level (scholarship_id, level)
select @sid, l.level from (select 'MASTER' as level union all select 'PHD') l where @fresh = 1;

insert into nad_scholarship_category_link (scholarship_id, category_id)
select @sid, c.id from nad_scholarship_category c
where c.code in ('CSC', 'CGS', 'TYPE_B') and @fresh = 1;

insert into nad_scholarship_intake (scholarship_id, term, application_close, sort_order)
select @sid, 'AUTUMN_SEPTEMBER', '2027-02-21', 0 from dual where @fresh = 1;

insert into nad_scholarship_eligibility (
  scholarship_id, age_min, age_max, nationality_scope, accepted_countries, in_china, ielts_min, toefl_min, hsk_min, notes)
select @sid, null, 40, 'EXCLUDE', 'CN', null, 6.0, 80, 4,
  'Age limit: 35 for a Master''s program, 40 for a PhD program. HSK 4 needs a total of at least 200 with no sub-score below 60 (Chinese-taught programs). IELTS 6.0 needs no sub-score below 6 (English-taught programs); an English-taught previous degree is also accepted, and native English speakers are exempt. Applicants must not be citizens of the People''s Republic of China.'
from dual where @fresh = 1;

insert into nad_scholarship_level_stipend (scholarship_id, level, amount, currency, frequency, duration_months, conditions)
select @sid, v.level, v.amount, 'CNY', 'MONTHLY', null, null
from (select 'MASTER' as level, 3000.00 as amount union all select 'PHD', 3500.00) v
where @fresh = 1;

insert into nad_scholarship_coverage (scholarship_id, kind, detail, sort_order)
select @sid, v.kind, v.detail, v.sort_order from (
  select 'TUITION' as kind, 'Full tuition waiver' as detail, 0 as sort_order
  union all select 'ACCOMMODATION', 'Free on-campus dormitory; off-campus subsidy of CNY 700 per month (Master) or CNY 1,000 per month (PhD)', 1
  union all select 'STIPEND', 'CNY 3,000 per month (Master); CNY 3,500 per month (PhD)', 2
  union all select 'MEDICAL_INSURANCE', 'Comprehensive medical insurance, CNY 800 per year', 3
) v where @fresh = 1;

insert into nad_scholarship_document_requirement (scholarship_id, doc_type, mandatory, note, sort_order)
select @sid, v.doc_type, v.mandatory, v.note, v.sort_order from (
  select 'APPLICATION_FORM' as doc_type, 1 as mandatory, 'Chinese Government Scholarship application form, filled in online' as note, 0 as sort_order
  union all select 'DEGREE_CERTIFICATE', 1, 'Notarized certificate of the highest degree or diploma. Expected graduates give official proof of student status. Documents not in Chinese or English need a notarized Chinese or English translation.', 1
  union all select 'TRANSCRIPT', 1, 'Notarized academic transcripts from the undergraduate program onwards, first to last semester, sealed by the academic affairs office or graduate school. Notarized English translation if not in Chinese or English.', 2
  union all select 'STUDY_PLAN', 1, 'At least 3,000 characters or words, in Chinese or English. A PhD study plan must be signed by the applicant''s Chinese supervisor.', 3
  union all select 'RECOMMENDATION_LETTER', 1, 'Two letters in Chinese or English from professors or associate professors, covering your learning goals, abilities and future growth.', 4
  union all select 'OTHER', 1, 'Acceptance letter from a supervisor of the chosen discipline. It is invalid unless the supervisor signs and approves it.', 5
  union all select 'LANGUAGE_TEST_REPORT', 1, 'Clear scan of HSK 4 or above, IELTS, TOEFL or another English proficiency certificate. Native English speakers are exempt.', 6
  union all select 'POLICE_CLEARANCE', 1, 'Non-criminal record report from the local public security authority, usually issued within 6 months before you apply.', 7
  union all select 'PHYSICAL_EXAM', 1, 'Photocopy of the Foreigner Physical Examination Form, completed in English with every item, a sealed photo, the physician''s signature and the hospital stamp. Valid for 6 months.', 8
  union all select 'PASSPORT', 1, 'Clear scan of the passport information page; it must not expire on or before September 2027. Applicants under 18 also give the documents of their legal guardian in China.', 9
  union all select 'CV', 0, 'CV, publications, personal work, award certificates and similar supporting material', 10
) v where @fresh = 1;

insert into nad_scholarship_field (scholarship_id, level, name, sort_order)
select @sid, f.level, f.name, f.sort_order from (
  select null as sid, null as level, null as name, null as sort_order from dual where false
  union all select null, 'MASTER', 'Forest Genetics and Tree Breeding', 0
  union all select null, 'MASTER', 'Silviculture', 1
  union all select null, 'MASTER', 'Forest Protection', 2
  union all select null, 'MASTER', 'Forest Management', 3
  union all select null, 'MASTER', 'Wildlife Protection and Utilization', 4
  union all select null, 'MASTER', 'Ornamental Plants and Horticulture Science', 5
  union all select null, 'MASTER', 'Water and Soil Conservation and Desertification Control', 6
  union all select null, 'MASTER', 'Carbon Neutrality Science and Technology', 7
  union all select null, 'MASTER', 'Smart Forestry', 8
  union all select null, 'MASTER', 'Materials Science and Engineering', 9
  union all select null, 'MASTER', 'Power Engineering and Engineering Thermal Physics', 10
  union all select null, 'MASTER', 'Wood Science and Technology', 11
  union all select null, 'MASTER', 'Chemical Engineering', 12
  union all select null, 'MASTER', 'Chemical Technology', 13
  union all select null, 'MASTER', 'Bio-chemical Engineering', 14
  union all select null, 'MASTER', 'Applied Chemistry', 15
  union all select null, 'MASTER', 'Chemical Processing Engineering of Forest Products', 16
  union all select null, 'MASTER', 'Biomass Energy Science and Engineering', 17
  union all select null, 'MASTER', 'Mechanical Engineering', 18
  union all select null, 'MASTER', 'Control Science and Engineering', 19
  union all select null, 'MASTER', 'Forest Engineering', 20
  union all select null, 'MASTER', 'Rock and Soil Engineering', 21
  union all select null, 'MASTER', 'Structural Engineering', 22
  union all select null, 'MASTER', 'Municipal Engineering', 23
  union all select null, 'MASTER', 'Disaster Prevention and Reduction Engineering', 24
  union all select null, 'MASTER', 'Bridge and Tunnel Engineering', 25
  union all select null, 'MASTER', 'Surveying and Mapping', 26
  union all select null, 'MASTER', 'Road and Rail Engineering', 27
  union all select null, 'MASTER', 'Civil Engineering Construction and Management', 28
  union all select null, 'MASTER', 'Applied Economics', 29
  union all select null, 'MASTER', 'Management Science and Engineering', 30
  union all select null, 'MASTER', 'Business Administration', 31
  union all select null, 'MASTER', 'Agricultural and Forestry Economics and Management', 32
  union all select null, 'MASTER', 'Journalism and Communication (Chinese-taught)', 33
  union all select null, 'MASTER', 'International Chinese Language Education (Chinese-taught)', 34
  union all select null, 'MASTER', 'Electronic Science and Technology', 35
  union all select null, 'MASTER', 'Computer Science and Technology', 36
  union all select null, 'MASTER', 'Urban and Rural Planning', 37
  union all select null, 'MASTER', 'Chemistry', 38
  union all select null, 'MASTER', 'Design Science', 39
  union all select null, 'MASTER', 'Furniture Design and Engineering', 40
  union all select null, 'MASTER', 'Food Science and Engineering', 41
  union all select null, 'MASTER', 'Fermentation Engineering', 42
  union all select null, 'MASTER', 'Pulp and Paper-making Technology', 43
  union all select null, 'MASTER', 'Printing and Packing Engineering', 44
  union all select null, 'MASTER', 'Traffic Information Engineering and Control', 45
  union all select null, 'MASTER', 'Transportation Planning and Management', 46
  union all select null, 'MASTER', 'Vehicle Application Engineering', 47
  union all select null, 'MASTER', 'Ecology', 48
  union all select null, 'MASTER', 'Environmental Science', 49
  union all select null, 'MASTER', 'Environmental Engineering', 50
  union all select null, 'MASTER', 'Bio-chemistry and Molecular Biology', 51
  union all select null, 'MASTER', 'Botany', 52
  union all select null, 'MASTER', 'Zoology', 53
  union all select null, 'MASTER', 'Microbiology', 54
  union all select null, 'PHD', 'Forest Genetics and Tree Breeding', 0
  union all select null, 'PHD', 'Silviculture', 1
  union all select null, 'PHD', 'Forest Protection', 2
  union all select null, 'PHD', 'Forest Management', 3
  union all select null, 'PHD', 'Wildlife Protection and Utilization', 4
  union all select null, 'PHD', 'Ornamental Plants and Horticulture Science', 5
  union all select null, 'PHD', 'Water and Soil Conservation and Desertification Control', 6
  union all select null, 'PHD', 'Carbon Neutrality Science and Technology', 7
  union all select null, 'PHD', 'Smart Forestry', 8
  union all select null, 'PHD', 'Wood Science and Technology', 9
  union all select null, 'PHD', 'Chemical Processing Engineering of Forest Products', 10
  union all select null, 'PHD', 'Biomass Energy Science and Engineering', 11
  union all select null, 'PHD', 'Mechanical Engineering', 12
  union all select null, 'PHD', 'Forest Engineering', 13
  union all select null, 'PHD', 'Civil Engineering', 14
  union all select null, 'PHD', 'Agricultural and Forestry Economics and Management', 15
  union all select null, 'PHD', 'Design Science', 16
  union all select null, 'PHD', 'Urban and Rural Planning', 17
  union all select null, 'PHD', 'Furniture Design and Engineering', 18
  union all select null, 'PHD', 'Fermentation Engineering', 19
  union all select null, 'PHD', 'Pulp and Paper-making Technology', 20
  union all select null, 'PHD', 'Printing and Packing Engineering', 21
  union all select null, 'PHD', 'Ecology', 22
  union all select null, 'PHD', 'Bio-chemistry and Molecular Biology', 23
  union all select null, 'PHD', 'Botany', 24
  union all select null, 'PHD', 'Zoology', 25
  union all select null, 'PHD', 'Microbiology', 26
) f where @fresh = 1;
