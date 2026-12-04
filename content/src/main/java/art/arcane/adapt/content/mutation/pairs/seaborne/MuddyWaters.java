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
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Excavation, second ability: fishing over a soft bottom can hook Treasure Hunter's loot. */
public final class MuddyWaters extends PairAbility<MuddyWaters.Config> {
  private static final Set<Id> WATER_COLUMN = Set.of(Id.minecraft("water"), Id.minecraft("seagrass"),
      Id.minecraft("tall_seagrass"), Id.minecraft("kelp"), Id.minecraft("kelp_plant"), Id.minecraft("sea_pickle"));
  private static final Set<Id> SOFT = Set.of(Id.minecraft("sand"), Id.minecraft("red_sand"), Id.minecraft("clay"),
      Id.minecraft("mud"), Id.minecraft("gravel"));
  private static final int MAX_DEPTH = 16;

  private final ExcavationLoot loot = new ExcavationLoot();

  public MuddyWaters(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("clay_ball"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    ItemEntityRef caught = SeaborneKit.caught(e);
    PlayerRef player = e.player();
    if (caught == null || getActiveLevel(player) <= 0 || !softBottom(e.hook().world().blockAt(e.hook().location()))) {
      return;
    }
    fire(player, null, e.hook().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerFishEvent e = context(PlayerFishEvent.class);
    ItemEntityRef caught = e == null ? null : SeaborneKit.caught(e);
    if (caught == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ExcavationLoot.Roll roll = loot.roll(ExcavationFinds.TREASURE_TABLE, ThreadLocalRandom.current());
    if (roll == null) {
      return Outcome.MISSED;
    }
    caught.setItem(SeaborneKit.item(roll.material(), roll.amount()));
    cue(caught.location(), new FxCue(SeaborneDeclarations.Cues.MUD_CLOUD, FxArgs.EMPTY), FxPriority.TRANSITION,
        FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.GLOW, 6, 0D, 0D, 0D, 0.3D, 0D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.2F));
    return Outcome.INSTANT;
  }

  private static boolean softBottom(BlockRef from) {
    BlockRef block = from;
    for (int depth = 0; depth < MAX_DEPTH && WATER_COLUMN.contains(block.type()); depth++) {
      block = block.relative(BlockFace.DOWN);
    }
    return SOFT.contains(block.type());
  }

  @ConfigDescription("Fishing in water with a sand, clay, gravel or mud bottom can hook Treasure Hunter's loot instead of a fish.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a catch over a soft bottom is treasure at levels 1, 2 and 3.", impact = "Higher values hook treasure more often.")
    double[] chanceByLevel = {0.05D, 0.08D, 0.12D};
  }
}
