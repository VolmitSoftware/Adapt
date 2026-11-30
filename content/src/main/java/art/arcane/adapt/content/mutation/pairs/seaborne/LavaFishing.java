package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Nether, third ability: with Fire Resistance on you, your rod fishes Nether loot out of lava. */
public final class LavaFishing extends PairAbility<LavaFishing.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id LAVA = Id.minecraft("lava");
  private static final List<Id> NETHER_LOOT = List.of(Id.minecraft("quartz"), Id.minecraft("quartz"),
      Id.minecraft("magma_cream"), Id.minecraft("magma_cream"), Id.minecraft("gold_nugget"), Id.minecraft("gold_nugget"),
      Id.minecraft("nether_wart"), Id.minecraft("glowstone_dust"), Id.minecraft("blaze_rod"), Id.minecraft("ghast_tear"));

  public LavaFishing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_rod"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(Math.min(1D, getConfig().baseChance * byLevel(getConfig().multiplierByLevel, level)), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    EntityRef hook = e.hook();
    if ((e.state() != PlayerFishEvent.State.REEL_IN && e.state() != PlayerFishEvent.State.IN_GROUND)
        || getActiveLevel(player) <= 0 || !player.hasEffect(FIRE_RESISTANCE) || hook.ticksLived() < getConfig().waitTicks
        || !(hook.isInLava() || LAVA.equals(hook.world().blockAt(hook.location()).type()))) {
      return;
    }
    fire(player, null, hook.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (ThreadLocalRandom.current().nextDouble() >= getConfig().baseChance * byLevel(getConfig().multiplierByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Id loot = NETHER_LOOT.get(ThreadLocalRandom.current().nextInt(NETHER_LOOT.size()));
    SeaborneKit.giveCatch(player, SeaborneKit.item(loot, 1));
    player.world().spawnExperience(player.location().position(), getConfig().vanillaXp);
    fx(player.location().add(0D, 0.5D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.FLAME, 8, 0D, 0.3D, 0D, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_LAVA_POP, 0.8F, 1.2F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("With Fire Resistance on you, a bobber left in lava and reeled in can bring up quartz, magma cream, blaze rods and other Nether loot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a lava cast catches something, before the level multiplier.", impact = "Higher values catch more often.")
    double baseChance = 0.5D;
    @ConfigDoc(value = "Times the catch chance at levels 1, 2 and 3.", impact = "Higher values catch more often.")
    double[] multiplierByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Ticks the bobber must sit in lava before a reel can catch.", impact = "Higher values make each catch take longer.")
    int waitTicks = 100;
    @ConfigDoc(value = "Vanilla XP dropped with each lava catch.", impact = "Higher values give more XP.")
    int vanillaXp = 2;
  }
}
