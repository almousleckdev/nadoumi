package com.nadoumi.scholarship.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nadoumi.common.media.MediaGateway;
import com.nadoumi.common.media.MediaUploadResult;
import com.nadoumi.common.outbox.OutboxWriter;
import com.nadoumi.scholarship.domain.Scholarship;
import com.nadoumi.scholarship.domain.ScholarshipCategory;
import com.nadoumi.scholarship.domain.enums.FundingModel;
import com.nadoumi.scholarship.mapper.ScholarshipMapper;
import com.nadoumi.scholarship.mapper.ScholarshipSearch;
import com.nadoumi.scholarship.web.request.ScholarshipRequest;
import com.nadoumi.university.service.UniversityService;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockMultipartFile;

class ScholarshipAdminServiceTest {

    private final ScholarshipMapper mapper = mock(ScholarshipMapper.class);
    private final MediaGateway media = mock(MediaGateway.class);
    private final ScholarshipAdminService service = new ScholarshipAdminService(
            mapper, mock(UniversityService.class), media,
            mock(OutboxWriter.class), mock(ScholarshipChildrenWriter.class));

    private static final long SCHOLARSHIP_ID = 7L;
    private static final long OLD_MEDIA_ID = 100L;
    private static final long NEW_MEDIA_ID = 200L;
    private static final MockMultipartFile IMAGE =
            new MockMultipartFile("file", "cover.jpg", "image/jpeg", new byte[] { 1, 2, 3 });

    private void givenStoredUploadReturns(long mediaId) {
        when(media.upload(any(MediaGateway.UploadSource.class), anyString(), anyString(), anyLong(), any(), any(),
                any(), anyLong())).thenReturn(new MediaUploadResult(mediaId, "https://cdn.test/" + mediaId + ".jpg"));
    }

    private static Scholarship row(long id) {
        Scholarship s = new Scholarship();
        s.setId(id);
        s.setTitle("CSC " + id);
        s.setCountry("CN");
        s.setFundingModel(FundingModel.FULLY);
        return s;
    }

    @Test
    void shouldReturnLevelsAndCategoriesOnEachListRow_whenStaffListsScholarships() {
        var filter = new ScholarshipSearch(null, null, null, null, null, null, null, null, null,
                List.of(), List.of(), List.of(), null, null, null, null, null, null);
        when(mapper.searchStaff(any())).thenReturn(List.of(row(1)));
        when(mapper.findLevels(1L)).thenReturn(List.of("MASTER", "PHD"));
        when(mapper.findCategories(1L)).thenReturn(List.of(new ScholarshipCategory(5L, "CSC", "CSC")));

        var page = service.list(filter, 0, 20);

        var view = page.content().get(0).view();
        assertThat(view.levels()).containsExactly("MASTER", "PHD");
        assertThat(view.categories()).containsExactly("CSC");
    }

    @Test
    void shouldRetirePreviousCover_whenANewCoverIsUploaded() {
        Scholarship stored = row(SCHOLARSHIP_ID);
        stored.setCoverMediaId(OLD_MEDIA_ID);
        when(mapper.findById(SCHOLARSHIP_ID)).thenReturn(stored);
        givenStoredUploadReturns(NEW_MEDIA_ID);

        service.uploadCover(SCHOLARSHIP_ID, IMAGE);

        verify(mapper).updateCoverMediaId(SCHOLARSHIP_ID, NEW_MEDIA_ID);
        verify(media).softDelete(OLD_MEDIA_ID, 0L);
    }

    @Test
    void shouldRetirePreviousHero_whenANewHeroIsUploaded() {
        Scholarship stored = row(SCHOLARSHIP_ID);
        stored.setHeroMediaId(OLD_MEDIA_ID);
        when(mapper.findById(SCHOLARSHIP_ID)).thenReturn(stored);
        givenStoredUploadReturns(NEW_MEDIA_ID);

        service.uploadHero(SCHOLARSHIP_ID, IMAGE);

        verify(mapper).updateHeroMediaId(SCHOLARSHIP_ID, NEW_MEDIA_ID);
        verify(media).softDelete(OLD_MEDIA_ID, 0L);
    }

    @Test
    void shouldNotRetireAnything_whenTheScholarshipHadNoCover() {
        when(mapper.findById(SCHOLARSHIP_ID)).thenReturn(row(SCHOLARSHIP_ID));
        givenStoredUploadReturns(NEW_MEDIA_ID);

        service.uploadCover(SCHOLARSHIP_ID, IMAGE);

        verify(mapper).updateCoverMediaId(SCHOLARSHIP_ID, NEW_MEDIA_ID);
        verify(media, never()).softDelete(anyLong(), anyLong());
    }

    @Test
    void shouldKeepPreviousCover_whenAnotherScholarshipStillUsesIt() {
        Scholarship stored = row(SCHOLARSHIP_ID);
        stored.setCoverMediaId(OLD_MEDIA_ID);
        when(mapper.findById(SCHOLARSHIP_ID)).thenReturn(stored);
        when(mapper.countMediaReferences(OLD_MEDIA_ID)).thenReturn(1);
        givenStoredUploadReturns(NEW_MEDIA_ID);

        service.uploadCover(SCHOLARSHIP_ID, IMAGE);

        verify(media, never()).softDelete(anyLong(), anyLong());
    }

    @Test
    void shouldKeepPreviousHero_whenAnotherScholarshipStillUsesIt() {
        Scholarship stored = row(SCHOLARSHIP_ID);
        stored.setHeroMediaId(OLD_MEDIA_ID);
        when(mapper.findById(SCHOLARSHIP_ID)).thenReturn(stored);
        when(mapper.countMediaReferences(OLD_MEDIA_ID)).thenReturn(1);
        givenStoredUploadReturns(NEW_MEDIA_ID);

        service.uploadHero(SCHOLARSHIP_ID, IMAGE);

        verify(media, never()).softDelete(anyLong(), anyLong());
    }

    private static ScholarshipRequest requestTitled(String title) {
        return new ScholarshipRequest(title, null, "CN", null, null, null, null, null, FundingModel.FULLY, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private static DuplicateKeyException duplicateOn(String key) {
        return new DuplicateKeyException("insert failed",
                new SQLException("Duplicate entry 'x' for key 'nad_scholarship." + key + "'"));
    }

    @Test
    void shouldRetryWithAnotherSlug_whenAConcurrentCreateTookTheSameSlugFirst() {
        List<String> attemptedSlugs = new ArrayList<>();
        doAnswer(call -> {
            attemptedSlugs.add(call.<Scholarship>getArgument(0).getSlug());
            if (attemptedSlugs.size() == 1) {
                throw duplicateOn("uk_scholarship_slug");
            }
            return 1;
        }).when(mapper).insert(any());
        when(mapper.findById(any())).thenReturn(row(SCHOLARSHIP_ID));

        service.create(requestTitled("Concurrent Title"));

        verify(mapper, times(2)).insert(any());
        assertThat(attemptedSlugs.get(0)).isEqualTo("concurrent-title");
        assertThat(attemptedSlugs.get(1)).startsWith("concurrent-title-").isNotEqualTo(attemptedSlugs.get(0));
    }

    @Test
    void shouldNotRetry_whenTheViolatedKeyIsNotTheSlug() {
        doAnswer(call -> {
            throw duplicateOn("uk_scholarship_reference");
        }).when(mapper).insert(any());

        assertThatThrownBy(() -> service.create(requestTitled("Another Title")))
                .isInstanceOf(DuplicateKeyException.class);
        verify(mapper, times(1)).insert(any());
    }
}
