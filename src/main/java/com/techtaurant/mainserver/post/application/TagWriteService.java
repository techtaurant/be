package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.common.lock.DistributedLock;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.entity.TaggedContent;
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TagWriteService {
    private final TagRepository tagRepository;
    private final DistributedLock distributedLock;

    public Set<Tag> resolveTags(Collection<String> tagNames) {
        List<String> normalizedNames = tagNames.stream()
                .map(UnicodeWhitespace::trim)
                .filter(tagName -> !UnicodeWhitespace.isBlank(tagName))
                .distinct()
                .toList();

        TaggedContent.validateTagNameCount(normalizedNames);

        if (normalizedNames.isEmpty()) {
            return Collections.emptySet();
        }

        List<Tag> existingTags = tagRepository.findByNameIn(normalizedNames);
        Set<String> existingTagNames =
                existingTags.stream().map(Tag::getName).collect(Collectors.toCollection(LinkedHashSet::new));
        List<Tag> newTags = new ArrayList<>();
        for (String tagName : normalizedNames) {
            if (existingTagNames.contains(tagName)) {
                continue;
            }
            Tag newTag = distributedLock.withLockAndTransaction("tag:" + tagName, () -> {
                Tag existingTag = tagRepository.findByName(tagName);
                if (existingTag != null) {
                    return existingTag;
                }
                return tagRepository.save(Tag.builder().name(tagName).build());
            });
            newTags.add(newTag);
        }

        Set<Tag> resolvedTags = new LinkedHashSet<>(existingTags);
        resolvedTags.addAll(newTags);
        return resolvedTags;
    }
}
