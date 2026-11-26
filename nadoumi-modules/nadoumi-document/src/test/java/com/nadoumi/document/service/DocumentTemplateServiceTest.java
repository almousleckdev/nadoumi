package com.nadoumi.document.service;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nadoumi.common.media.MediaGateway;
import com.nadoumi.document.domain.DocumentTemplate;
import com.nadoumi.document.mapper.DocumentTemplateMapper;
import org.junit.jupiter.api.Test;

class DocumentTemplateServiceTest {

    private static final long TEMPLATE_ID = 5L;
    private static final long MEDIA_ID = 100L;
    private static final long USER_ID = 1L;

    private final DocumentTemplateMapper mapper = mock(DocumentTemplateMapper.class);
    private final MediaGateway media = mock(MediaGateway.class);
    private final DocumentTemplateService service = new DocumentTemplateService(mapper, media);

    private void givenTemplate() {
        DocumentTemplate template = new DocumentTemplate();
        template.setMediaId(MEDIA_ID);
        when(mapper.findById(TEMPLATE_ID)).thenReturn(template);
    }

    @Test
    void shouldRetireTheFile_whenNoOtherTemplateUsesIt() {
        givenTemplate();

        service.remove(TEMPLATE_ID, USER_ID);

        verify(mapper).delete(TEMPLATE_ID);
        verify(media).softDelete(MEDIA_ID, USER_ID);
    }

    @Test
    void shouldKeepTheFile_whenAnotherTemplateStillUsesIt() {
        givenTemplate();
        when(mapper.countByMediaId(MEDIA_ID)).thenReturn(1);

        service.remove(TEMPLATE_ID, USER_ID);

        verify(mapper).delete(TEMPLATE_ID);
        verify(media, never()).softDelete(anyLong(), anyLong());
    }
}
