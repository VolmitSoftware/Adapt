package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FoodPort;
import art.arcane.adapt.api.world.FoodSpec;
import art.arcane.adapt.content.adaptation.nether.NetherCrimsonFeast;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Where Nether plants are granted as real food, eating one through the grant fires the feast pairs. */
class CrimsonFeastFoodGrantTest {
  private static final Id CRIMSON_ROOTS = Id.minecraft("crimson_roots");
  private static final List<Id> FEASTS = new CopyOnWriteArrayList<>();

  static {
    NetherCrimsonFeast.onFeast(CrimsonFeastFoodGrantTest.class.getName(), (PlayerRef player, Id plant) -> FEASTS.add(plant));
  }

  @TempDir
  Path data;

  private final Map<Id, FoodSpec> grants = new ConcurrentHashMap<>();
  private NetherBench nether;

  @BeforeEach
  void start() {
    FEASTS.clear();
    AdaptPorts.install(FoodPort.class, new FoodPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean grant(PlayerRef player, Id item, FoodSpec spec) {
        grants.put(item, spec);
        return true;
      }
    });
    nether = new NetherBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    nether.close();
    AdaptPorts.uninstall(FoodPort.class);
  }

  @Test
  void eatingAGrantedPlantFiresTheFeastOnceForThatPlant() {
    nether.learn(AbilitySlot.THIRD, 1, FungusRunner.class);
    NetherCrimsonFeast feast = (NetherCrimsonFeast) AdaptApi.content().adaptation(NetherCrimsonFeast.ID).orElseThrow();
    feast.onTick();
    nether.bench.advance(1);
    assertThat(grants).containsKey(CRIMSON_ROOTS);

    grants.get(CRIMSON_ROOTS).onEaten().accept(nether.bench.player);

    assertThat(FEASTS).containsExactly(CRIMSON_ROOTS);
    assertThat(nether.bench.adapt.post(new EntityExhaustionEvent(nether.bench.player,
        EntityExhaustionEvent.Reason.SPRINT, 0.1F)).isCancelled()).isTrue();
  }
}
