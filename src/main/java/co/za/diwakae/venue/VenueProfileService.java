package co.za.diwakae.venue;

import co.za.diwakae.event.VenueSummary;
import co.za.diwakae.venue.dto.VenueCreateRequest;
import co.za.diwakae.venue.dto.VenueProfileRequest;
import co.za.diwakae.venue.dto.VenueProfileResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The profile lifecycle of a venue page: create, list, public read and update.
 *
 * <p>One account may own several venue pages. Every owner-scoped lookup resolves the page by its
 * id and the authenticated account together, so another account's page answers 404 rather than
 * 403. The owner id always comes from the principal, never from a request body.</p>
 *
 * <p>The read-only {@link co.za.diwakae.event.VenueSummaryProvider} seam the event feed uses is
 * kept in a thin adapter, {@link VenueService}, which delegates its summary and ownership lookups
 * to this service.</p>
 */
@Service
public class VenueProfileService {

    private static final int MAX_NAME_LENGTH = 255;
    private static final int MAX_PHONE_LENGTH = 64;
    private static final int MAX_POSTAL_CODE_LENGTH = 16;

    private final VenueProfileRepository venueProfileRepository;
    private final VenueResponseMapper responseMapper;

    public VenueProfileService(VenueProfileRepository venueProfileRepository,
                               VenueResponseMapper responseMapper) {
        this.venueProfileRepository =
                Objects.requireNonNull(venueProfileRepository, "venueProfileRepository");
        this.responseMapper = Objects.requireNonNull(responseMapper, "responseMapper");
    }

    /**
     * Creates one more venue page for the authenticated account. Only the name is required; the
     * remaining required columns receive safe defaults until the venue edits them.
     */
    @Transactional
    public VenueProfileResponse createProfile(Long accountId, VenueCreateRequest request) {
        Objects.requireNonNull(accountId, "accountId");
        Objects.requireNonNull(request, "request");

        VenueProfile profile = newProfile(accountId, request);
        return responseMapper.toResponse(venueProfileRepository.save(profile));
    }

    /** Every venue page owned by the authenticated account. */
    @Transactional(readOnly = true)
    public List<VenueProfileResponse> getProfiles(Long accountId) {
        Objects.requireNonNull(accountId, "accountId");
        return venueProfileRepository.findByUserIdOrderByIdAsc(accountId).stream()
                .map(responseMapper::toResponse)
                .toList();
    }

    /** One public venue page. It carries no account id, email or password hash. */
    @Transactional(readOnly = true)
    public VenueProfileResponse getPublicProfile(Long venueId) {
        VenueProfile profile = venueProfileRepository.findWithImagesById(venueId)
                .orElseThrow(VenueProfileNotFoundException::new);
        return responseMapper.toResponse(profile);
    }

    /**
     * Partial update of one owned venue page. Only fields present in the request change; the owner
     * always comes from the authenticated account. Another account's page is a 404.
     */
    @Transactional
    public VenueProfileResponse updateProfile(Long venueId, Long accountId,
                                              VenueProfileRequest request) {
        Objects.requireNonNull(request, "request");
        VenueProfile profile = venueProfileRepository.findByIdAndUserId(venueId, accountId)
                .orElseThrow(VenueProfileNotFoundException::new);

        applyChanges(profile, request);
        profile.setUpdatedAt(Instant.now());
        return responseMapper.toResponse(profile);
    }

    @Transactional(readOnly = true)
    public Map<Long, VenueSummary> summariesFor(Collection<Long> venueProfileIds) {
        if (venueProfileIds == null || venueProfileIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> ids = Set.copyOf(venueProfileIds);
        Map<Long, VenueSummary> summaries = new HashMap<>();
        for (VenueProfile profile : venueProfileRepository.findByIdIn(ids)) {
            summaries.put(profile.getId(), new VenueSummary(
                    profile.getVenueName(),
                    responseMapper.cardImageUrl(profile).orElse(VenueSummary.NO_IMAGE)));
        }
        return Map.copyOf(summaries);
    }

    @Transactional(readOnly = true)
    public boolean isOwnedBy(Long venueProfileId, Long userId) {
        if (venueProfileId == null || userId == null) {
            return false;
        }
        return venueProfileRepository.existsByIdAndUserId(venueProfileId, userId);
    }

    private static VenueProfile newProfile(Long accountId, VenueCreateRequest request) {
        String venueName = requireText(request.venueName(), "venueName", MAX_NAME_LENGTH);
        String contactPerson =
                optionalText(request.contactPerson(), venueName, "contactPerson", MAX_NAME_LENGTH);
        String phone = optionalText(request.phone(), "", "phone", MAX_PHONE_LENGTH);
        String streetAddress =
                optionalText(request.streetAddress(), "", "streetAddress", MAX_NAME_LENGTH);
        String suburb = optionalText(request.suburb(), "", "suburb", MAX_NAME_LENGTH);
        String postalCode =
                optionalText(request.postalCode(), "", "postalCode", MAX_POSTAL_CODE_LENGTH);
        VenueType venueType = request.venueType() == null ? VenueType.OTHER : request.venueType();
        Instant now = Instant.now();

        return new VenueProfile(
                accountId,
                venueName,
                contactPerson,
                phone,
                streetAddress,
                suburb,
                postalCode,
                venueType,
                request.description(),
                now,
                now);
    }

    private static void applyChanges(VenueProfile profile, VenueProfileRequest request) {
        if (request.venueName() != null) {
            profile.setVenueName(requireText(request.venueName(), "venueName", MAX_NAME_LENGTH));
        }
        if (request.contactPerson() != null) {
            profile.setContactPerson(
                    requireText(request.contactPerson(), "contactPerson", MAX_NAME_LENGTH));
        }
        if (request.phone() != null) {
            profile.setPhone(requireText(request.phone(), "phone", MAX_PHONE_LENGTH));
        }
        if (request.streetAddress() != null) {
            profile.setStreetAddress(
                    requireText(request.streetAddress(), "streetAddress", MAX_NAME_LENGTH));
        }
        if (request.suburb() != null) {
            profile.setSuburb(requireText(request.suburb(), "suburb", MAX_NAME_LENGTH));
        }
        if (request.postalCode() != null) {
            profile.setPostalCode(
                    requireText(request.postalCode(), "postalCode", MAX_POSTAL_CODE_LENGTH));
        }
        if (request.venueType() != null) {
            profile.setVenueType(request.venueType());
        }
        if (request.description() != null) {
            profile.setDescription(request.description());
        }
    }

    private static String optionalText(String value, String defaultValue, String field,
                                       int maxLength) {
        return value == null ? defaultValue : requireText(value, field, maxLength);
    }

    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new InvalidVenueProfileException(field + ": must not be blank");
        }
        if (value.length() > maxLength) {
            throw new InvalidVenueProfileException(
                    field + ": must be at most " + maxLength + " characters");
        }
        return value;
    }
}
