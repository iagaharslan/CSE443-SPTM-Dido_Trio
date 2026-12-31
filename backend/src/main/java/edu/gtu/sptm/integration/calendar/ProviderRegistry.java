package edu.gtu.sptm.integration.calendar;

import edu.gtu.sptm.domain.enums.CalendarProvider;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Finds the adapter of a provider; every adapter bean registers itself (NFR-12). */
@Component
public class ProviderRegistry {

    private final Map<CalendarProvider, CalendarProviderAdapter> adapters = new EnumMap<>(CalendarProvider.class);

    public ProviderRegistry(List<CalendarProviderAdapter> all) {
        all.forEach(a -> adapters.put(a.provider(), a));
    }

    public Optional<CalendarProviderAdapter> find(CalendarProvider provider) {
        return Optional.ofNullable(adapters.get(provider));
    }
}
