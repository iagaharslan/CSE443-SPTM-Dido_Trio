package edu.gtu.sptm.application.sync;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FieldMergerTest {

    private static ObjectNode json(String text) {
        try {
            return (ObjectNode) new ObjectMapper().readTree(text.replace('\'', '"'));
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    @Test
    void otherFieldsOfTheServerAreKept() {
        var r = FieldMerger.merge(json("{'a':1}"), json("{'a':2}"), json("{'a':1,'b':9}"));
        assertThat(r.conflicts()).isEmpty();
        assertThat(r.merged()).isEqualTo(json("{'a':2,'b':9}"));
    }

    @Test
    void bothSidesChangedTheSameField() {
        assertThat(FieldMerger.merge(json("{'a':1}"), json("{'a':2}"), json("{'a':3}")).conflicts()).containsExactly("a");
        assertThat(FieldMerger.merge(json("{'a':1}"), json("{'a':3}"), json("{'a':3}")).conflicts()).isEmpty();
        assertThat(FieldMerger.merge(null, json("{'a':2}"), json("{'a':1}")).conflicts()).containsExactly("a");
    }

    @Test
    void comparesMeaningNotSpelling() {
        ObjectNode server = json("{'t':'2026-01-01T10:00:00Z','n':null,'ids':['a','b'],'list':[{'text':'x','done':true}]}");
        ObjectNode same = json("{'t':'2026-01-01T10:00:00.000Z','ids':['b','a'],'list':[{'text':'x','done':true,'position':0}]}");
        assertThat(FieldMerger.merge(null, same, server).merged()).isEqualTo(server);
        // A missing base value was null.
        assertThat(FieldMerger.merge(json("{'n':null}"), json("{'n':'x'}"), json("{}")).conflicts()).isEmpty();
    }
}
