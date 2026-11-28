package co.za.diwakae.event;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A validated request to reorder one event's images.
 *
 * <p>The list must be non-empty, null-free, duplicate-free, the same size as the event's current
 * image set, and contain only that event's image ids. Validation happens before any row is touched,
 * so a rejected order can never partially rewrite the table.</p>
 */
record EventImageOrder(List<Long> ids) {

    EventImageOrder {
        ids = List.copyOf(Objects.requireNonNull(ids, "ids"));
    }

    static EventImageOrder of(List<Long> imageIds, List<EventImage> images) {
        if (imageIds == null || imageIds.isEmpty()) {
            throw new InvalidEventImageOrderException("imageIds: must not be empty");
        }
        if (imageIds.stream().anyMatch(Objects::isNull)) {
            throw new InvalidEventImageOrderException("imageIds: must not contain null");
        }
        if (new HashSet<>(imageIds).size() != imageIds.size()) {
            throw new InvalidEventImageOrderException("imageIds: must not contain duplicates");
        }
        if (imageIds.size() != images.size()) {
            throw new InvalidEventImageOrderException(
                    "imageIds: must list exactly " + images.size() + " image(s)");
        }

        Set<Long> ownedIds = images.stream()
                .map(EventImage::getId)
                .collect(Collectors.toSet());
        if (!ownedIds.equals(Set.copyOf(imageIds))) {
            throw new InvalidEventImageOrderException(
                    "imageIds: must list only this event's images");
        }
        return new EventImageOrder(imageIds);
    }

    static List<Long> idsOf(List<EventImage> images) {
        return images.stream().map(EventImage::getId).toList();
    }
}
