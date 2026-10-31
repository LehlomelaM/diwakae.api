package co.za.diwakae.genre;

import co.za.diwakae.genre.dto.GenreResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
public class GenreService {

    private final GenreRepository genreRepository;

    public GenreService(GenreRepository genreRepository) {
        this.genreRepository = Objects.requireNonNull(genreRepository, "genreRepository");
    }

    @Transactional(readOnly = true)
    public List<GenreResponse> getGenres() {
        return genreRepository.findAllByOrderByNameAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    private GenreResponse toResponse(Genre genre) {
        return new GenreResponse(genre.getId(), genre.getName());
    }
}
