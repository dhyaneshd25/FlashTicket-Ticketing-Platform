package com.flashticket.web;

import com.flashticket.inventory.EventShow;
import com.flashticket.inventory.EventShowRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HomeControllerTest {

    @Mock private EventShowRepository eventShowRepository;

    @InjectMocks private HomeController homeController;

    @Test
    void homeQueriesOnlyShowsOnOrAfterStartOfToday() {
        EventShow upcoming = new EventShow();
        upcoming.setTitle("Future Show");
        when(eventShowRepository.findByShowTimeGreaterThanEqualOrderByShowTimeAsc(any(Instant.class)))
                .thenReturn(List.of(upcoming));

        Model model = new ExtendedModelMap();
        String view = homeController.home(model);

        assertEquals("index", view);
        assertEquals(List.of(upcoming), model.getAttribute("shows"));

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(eventShowRepository).findByShowTimeGreaterThanEqualOrderByShowTimeAsc(cutoff.capture());
        assertEquals(LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC), cutoff.getValue());
    }
}
