package co.za.diwakae.city;

import co.za.diwakae.city.dto.CityResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
public class CityService {

    private final CityRepository cityRepository;

    public CityService(CityRepository cityRepository) {
        this.cityRepository = Objects.requireNonNull(cityRepository, "cityRepository");
    }

    @Transactional(readOnly = true)
    public List<CityResponse> getCities() {
        return cityRepository.findAllByOrderByNameAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    private CityResponse toResponse(City city) {
        return new CityResponse(city.getId(), city.getName());
    }
}
