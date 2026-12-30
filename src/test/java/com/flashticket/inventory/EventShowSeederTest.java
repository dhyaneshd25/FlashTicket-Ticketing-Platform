package com.flashticket.inventory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventShowSeederTest {

    @Mock private EventShowRepository eventShowRepository;
    @Mock private InventoryService inventoryService;

    @InjectMocks private EventShowSeeder seeder;

    @Test
    void seedsDefaultShowsAndRedisWhenCollectionIsEmpty() {
        when(eventShowRepository.count()).thenReturn(0L);
        when(eventShowRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        seeder.seedInitialShows();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EventShow>> captor = ArgumentCaptor.forClass(List.class);
        verify(eventShowRepository).saveAll(captor.capture());
        assertEquals(4, captor.getValue().size());
        verify(inventoryService, times(4)).seedAvailability(any(), anyInt());
    }

    @Test
    void skipsSeedingWhenShowsAlreadyExist() {
        when(eventShowRepository.count()).thenReturn(2L);

        seeder.seedInitialShows();

        verify(eventShowRepository, never()).saveAll(anyList());
        verify(inventoryService, never()).seedAvailability(any(), anyInt());
    }
}
