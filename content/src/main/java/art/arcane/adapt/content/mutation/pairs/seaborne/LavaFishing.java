package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BuoyancyPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.Environment;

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

  private static boolean hotLine(PlayerRef player) {
    return player.world().environment() == Environment.NETHER || player.hasEffect(FIRE_RESISTANCE);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onCast(PlayerFishEvent e) {
    PlayerRef player = e.player();
    BuoyancyPort buoyancy = BuoyancyPort.current();
    if (e.state() != PlayerFishEvent.State.FISHING || !buoyancy.available() || getActiveLevel(player) <= 0
        || !hotLine(player)) {
      return;
    }
    EntityRef hook = e.hook();
    if (hook != null && buoyancy.buoyant(hook, LAVA, 0)) {
      cue(hook, FxCue.of(SeaborneDeclarations.Cues.LAVA_BOBBER), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> {
          });
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    EntityRef hook = e.hook();
    if (hook == null || (e.state() != PlayerFishEvent.State.REEL_IN && e.state() != PlayerFishEvent.State.IN_GROUND)
        || getActiveLevel(player) <= 0 || !hotLine(player) || hook.ticksLived() < getConfig().waitTicks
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
    ItemRef caught = SeaborneKit.item(loot, 1);
    Loc bobber = use.at();
    if (bobber != null) {
      SeaborneKit.flyTo(player, caught.copy(), bobber);
      cue(bobber,
          new FxCue(SeaborneDeclarations.Cues.LAVA_CATCH, FxArgs.builder().entity("target", player.uuid()).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          });
    }
    SeaborneKit.giveCatch(player, caught);
    player.world().spawnExperience(player.location().position(), getConfig().vanillaXp);
    cue(player.location().add(0D, 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.LAVA_HAUL, FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.FLAME, 8, 0D, 0.3D, 0D, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_LAVA_POP, 0.8F, 1.2F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Fish lava in the Nether, or use Fire Resistance elsewhere. Let the bobber settle for two seconds before reeling in quartz, magma cream, blaze rods or other Nether loot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a lava cast catches something, before the level multiplier.", impact = "Higher values catch more often.")
    double baseChance = 0.5D;
    @ConfigDoc(value = "Times the catch chance at levels 1, 2 and 3.", impact = "Higher values catch more often.")
    double[] multiplierByLevel = {1.25D, 1.6D, 2D};
    @ConfigDoc(value = "Ticks the bobber must sit in lava before a reel can catch.", impact = "Higher values make each catch take longer.")
    int waitTicks = 40;
    @ConfigDoc(value = "Vanilla XP dropped with each lava catch.", impact = "Higher values give more XP.")
    int vanillaXp = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{16_000L, 12_000L, 8_000L};
    }
  }
}
