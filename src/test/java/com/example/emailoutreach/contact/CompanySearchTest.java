package com.example.emailoutreach.contact;

import com.example.emailoutreach.contact.ContactStore.CompanyCounts;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CompanySearchTest {

    private final ContactStore store = mock(ContactStore.class);
    private final CompanySearch search = new CompanySearch(store);

    private static CompanyCounts company(String name, long sent, long responded, long failed) {
        Map<String, Long> statuses = MongoContactStore.emptyStatuses();
        statuses.put("SENT", sent);
        statuses.put("RESPONDED", responded);
        statuses.put("FAILED", failed);
        return new CompanyCounts(name, sent + responded + failed, statuses, null);
    }

    private void companies(CompanyCounts... rows) {
        when(store.companyCounts(any())).thenAnswer(call -> {
            Collection<String> only = call.getArgument(0);
            List<CompanyCounts> out = new ArrayList<>();
            for (CompanyCounts c : rows) {
                if (only == null || only.contains(c.companyName())) out.add(c);
            }
            return out;
        });
        when(store.companyNames()).thenReturn(java.util.Arrays.stream(rows).map(CompanyCounts::companyName).toList());
    }

    @Test
    void listsEveryCompanyAtoZWithEveryStatus() {
        companies(company("Zomato", 1, 0, 0), company("airtel", 12, 3, 2));

        CompanySearch.Result result = search.find(null, Set.of(), null);

        assertThat(result.engine()).isEqualTo("none");
        assertThat(result.companies()).extracting(CompanyCounts::companyName).containsExactly("airtel", "Zomato");
        assertThat(result.companies().get(0).statuses()).containsEntry("SENT", 12L).containsEntry("RESPONDED", 3L).containsEntry("FAILED", 2L);
    }

    @Test
    void usesAtlasSearchScores() {
        companies(company("Airtel", 1, 0, 0), company("Air India", 1, 0, 0), company("Infosys", 1, 0, 0));
        when(store.searchCompanyNames("air", CompanySearch.MAX_RESULTS)).thenReturn(Map.of("Airtel", 3.0, "Air India", 2.0));

        CompanySearch.Result result = search.find("air", Set.of(), null);

        assertThat(result.engine()).isEqualTo("atlas");
        assertThat(result.companies()).extracting(CompanyCounts::companyName).containsExactly("Airtel", "Air India");
        assertThat(result.companies().get(0).score()).isEqualTo(3.0);
    }

    @Test
    void fallsBackWhenAtlasSearchFailsOrFindsNothing() {
        companies(company("Airtel", 1, 0, 0), company("Infosys", 1, 0, 0));
        when(store.searchCompanyNames(anyString(), anyInt())).thenThrow(new RuntimeException("$search not allowed"));

        CompanySearch.Result typo = search.find("airtle", Set.of(), null);
        assertThat(typo.engine()).isEqualTo("simple");
        assertThat(typo.companies()).extracting(CompanyCounts::companyName).containsExactly("Airtel");

        org.mockito.Mockito.reset(store);
        companies(company("Airtel", 1, 0, 0), company("Infosys", 1, 0, 0));
        when(store.searchCompanyNames(anyString(), anyInt())).thenReturn(Map.of());
        assertThat(search.find("zzzz", Set.of(), null).companies()).isEmpty();
        assertThat(search.find("infos", Set.of(), null).companies()).extracting(CompanyCounts::companyName).containsExactly("Infosys");
    }

    @Test
    void filtersByStatusAndSortsByCount() {
        companies(company("A", 5, 0, 1), company("B", 1, 4, 0), company("C", 2, 1, 3));

        assertThat(search.find("", Set.of("FAILED"), "failed").companies())
                .extracting(CompanyCounts::companyName).containsExactly("C", "A");
        assertThat(search.find("", Set.of(), "responded").companies())
                .extracting(CompanyCounts::companyName).containsExactly("B", "C", "A");
        assertThat(search.find("", Set.of(), "total").companies())
                .extracting(CompanyCounts::companyName).containsExactly("A", "C", "B");
        assertThat(search.find("", Set.of("RESPONDED", "FAILED"), "name").companies())
                .extracting(CompanyCounts::companyName).containsExactly("A", "B", "C");
    }

    @Test
    void localMatchHandlesPartsAndTypos() {
        List<String> names = List.of("Airtel", "Tata Consultancy Services", "Infosys", "Air India");

        assertThat(CompanySearch.localMatch("air", names).keySet()).containsExactlyInAnyOrder("Airtel", "Air India");
        assertThat(CompanySearch.localMatch("consultncy", names)).containsKey("Tata Consultancy Services");
        assertThat(CompanySearch.localMatch("infosis", names)).containsKey("Infosys");
        assertThat(CompanySearch.localMatch("xyz", names)).isEmpty();
        assertThat(CompanySearch.distance("airtle", "airtel")).isEqualTo(1);
    }
}
