package com.footballstats.backend.service;

import com.footballstats.backend.repository.MediaAssetRepository;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MediaAssetServiceTest {
    private final MediaAssetRepository repository = mock(MediaAssetRepository.class);
    private final MediaAssetService service = new MediaAssetService(repository);

    @Test void invalidUploadsDoNotReplacePreviousLogo() {
        for (String data : new String[]{"data:image/svg+xml;base64,PHN2Zz4=", "data:image/png;base64,PHN2Zz4=",
                "data:application/pdf;base64,JVBERi0xLjQ=", "data:image/png;base64," + "A".repeat(7_000_000)}) {
            assertThatIllegalArgumentException().isThrownBy(() -> service.saveAsset("TEAM", 1L, "TEAM_LOGO", data, null));
        }
        verifyNoInteractions(repository);
    }

    @Test void deactivatesOnlyTheReplacedSlot() {
        service.saveAsset("TEAM", 1L, "TEAM_LOGO", "data:image/png;base64,iVBORw0KGgo=", null);
        verify(repository).deactivatePrevious("TEAM", 1L, "TEAM_LOGO");
        verify(repository).save(any());
    }
}
