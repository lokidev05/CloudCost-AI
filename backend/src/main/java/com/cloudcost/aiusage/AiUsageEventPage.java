package com.cloudcost.aiusage;

import org.springframework.data.domain.Page;
import java.util.List;

public record AiUsageEventPage(List<AiUsageEventView> content, int number, int size,
                               long totalElements, int totalPages, boolean first, boolean last,
                               boolean hasNext) {
    static AiUsageEventPage from(Page<AiUsageEventView> page) {
        return new AiUsageEventPage(page.getContent(), page.getNumber(), page.getSize(),
            page.getTotalElements(), page.getTotalPages(), page.isFirst(), page.isLast(), page.hasNext());
    }
}
