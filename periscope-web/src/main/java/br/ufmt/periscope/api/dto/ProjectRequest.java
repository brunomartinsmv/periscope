package br.ufmt.periscope.api.dto;

import java.util.List;

public record ProjectRequest(
        String title,
        String description,
        Boolean isPublic,
        List<String> observerIds
) {
}
