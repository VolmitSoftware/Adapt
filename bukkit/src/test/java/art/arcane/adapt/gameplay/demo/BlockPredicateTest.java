package art.arcane.adapt.gameplay.demo;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BlockPredicateTest {
    @Test
    void aBareNameGetsTheMinecraftNamespace() {
        assertThat(BlockPredicate.parse("stone")).isEqualTo(new BlockPredicate("minecraft:stone", false, Map.of()));
    }

    @Test
    void aHashMarksATag() {
        assertThat(BlockPredicate.parse("#minecraft:logs")).isEqualTo(new BlockPredicate("minecraft:logs", true, Map.of()));
    }

    @Test
    void statesAreParsedInOrder() {
        BlockPredicate predicate = BlockPredicate.parse("oak_log[axis=y,waterlogged=false]");

        assertThat(predicate.id()).isEqualTo("minecraft:oak_log");
        assertThat(predicate.states()).containsExactly(Map.entry("axis", "y"), Map.entry("waterlogged", "false"));
    }

    @Test
    void statesMatchOnlyWhenEveryNamedStateHasThatValue() {
        BlockPredicate predicate = BlockPredicate.parse("oak_log[axis=y]");

        assertThat(predicate.statesMatch("minecraft:oak_log[axis=y]")).isTrue();
        assertThat(predicate.statesMatch("minecraft:oak_log[axis=x]")).isFalse();
        assertThat(predicate.statesMatch("minecraft:stone")).isFalse();
        assertThat(BlockPredicate.parse("stone").statesMatch("minecraft:stone")).isTrue();
    }

    @Test
    void malformedPredicatesAreRejected() {
        assertThatThrownBy(() -> BlockPredicate.parse("oak_log[axis]")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BlockPredicate.parse("oak_log[axis=y")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BlockPredicate.parse("Oak Log")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BlockPredicate.parse("")).isInstanceOf(IllegalArgumentException.class);
    }
}
