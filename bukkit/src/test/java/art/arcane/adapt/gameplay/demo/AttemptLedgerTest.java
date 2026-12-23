package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.api.internal.MutationRuntime;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AttemptLedgerTest {
    private static final String ID = "adapt:mutated/axes/adapt/stealth/second";
    private final MutationRuntime engine = mock(MutationRuntime.class);
    private final Signature<?> signature = mock(Signature.class);
    private final PlayerRef player = mock(PlayerRef.class);
    private final AttemptLedger ledger = new AttemptLedger();
    private final MutationRuntime counted = ledger.around(engine);

    @BeforeEach
    void start() {
        when(player.uuid()).thenReturn(new UUID(1L, 2L));
        when(signature.getSlot()).thenReturn(new MutationSlot(new SkillPair(Id.adapt("axes"), Id.adapt("stealth")), AbilitySlot.SECOND));
    }

    @Test
    void aRefusalAMissAndAHitAreToldApart() {
        when(engine.ready(any(), any())).thenReturn(false, true, true);
        when(engine.fire(any(), any(), any(), any(), anyBoolean())).thenReturn(false, false, true);

        assertThat(counted.fire(signature, player, null, null, false)).isFalse();
        assertThat(counted.fire(signature, player, null, null, false)).isFalse();
        assertThat(counted.fire(signature, player, null, null, false)).isTrue();

        assertThat(ledger.line(player.uuid(), ID)).isEqualTo("ADAPT_QA DEMO ATTEMPTS " + ID + " refused=1 missed=1 landed=1");
    }

    @Test
    void anAbilityThatNeverTriedReadsZeroAndAResetForgets() {
        when(engine.ready(any(), any())).thenReturn(true);
        counted.fire(signature, player, null, null, false);
        ledger.reset(player.uuid());

        assertThat(ledger.line(player.uuid(), ID)).endsWith("refused=0 missed=0 landed=0");
    }

    @Test
    void otherCallsAndTheirExceptionsPassThrough() {
        when(engine.parentsEnabled(any())).thenReturn(true);
        when(engine.kit(any(Id.class))).thenThrow(new IllegalArgumentException("no kit"));

        assertThat(counted.parentsEnabled(signature.getSlot().pair())).isTrue();
        assertThatThrownBy(() -> counted.kit(Id.adapt("none"))).isInstanceOf(IllegalArgumentException.class).hasMessage("no kit");
    }
}
