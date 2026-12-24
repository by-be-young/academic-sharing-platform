package com.asp.search.application;

import com.asp.search.domain.OutputSearch.InvalidQuery;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** 学者目录的参数约束独立于成果检索。 */
class SearchScholarsTest {
    private final SearchScholars service = new SearchScholars(q -> {
        assertEquals("林一", q.name());
        return new SearchScholars.Page(List.of(), 0, q.page(), q.size(), null, List.of());
    });

    private SearchScholars.Query query(String name, String sort, int page, int size) {
        return new SearchScholars.Query(name, List.of(), List.of(), sort, List.of(), page, size);
    }

    @Test
    void limitsWindowAndRejectsInvalidInputs() {
        assertEquals(100, service.execute(query(" 林一 ", "name", 1, 120)).size());
        for (var invalid : List.of(query("", "name", 1, 20), query("林一", "citations", 1, 20),
                query("林一", "name", 0, 1), query("林一", "name", 1, 0), query("林一", "name", 101, 100))) {
            assertThrows(InvalidQuery.class, () -> service.execute(invalid));
        }
    }
}
