package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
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
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Herbalism, third ability: on grass, farmland, hay or crops, Untouchable rolls longer falls than it
 * could on bare ground, and the crops you land on are not trampled.
 */
public final class HaystackRoll extends PairAbility<HaystackRoll.Config> {
  private static final Id CUE = Id.adapt("agility/haystack_roll");
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Set<Id> SOFT = Set.of(Id.minecraft("grass_block"), FARMLAND, Id.minecraft("hay_block"),
      Id.minecraft("moss_block"), Id.minecraft("short_grass"), Id.minecraft("tall_grass"));
  private final Map<UUID, Long> landedAt = playerState();

  public HaystackRoll(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hay_block"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
  }

  /** Runs after Untouchable's HIGHEST roll, on the falls it found too long. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player) || !soft(player)) {
      return;
    }
    int level = getActiveLevel(player);
    Untouchable guard = AgilityMoves.untouchable();
    int guardLevel = AgilityMoves.level(guard, player);
    if (level <= 0 || guardLevel <= 0) {
      return;
    }
    landedAt.put(player.uuid(), AgilityMoves.now());
    double reach = guard.getMaxRolledFall(guardLevel) * (1D + byLevel(getConfig().longerByLevel, level));
    if (player.fallDistance() <= reach) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityChangeBlockEvent e) {
    if (landedAt.isEmpty() || !(e.entity() instanceof PlayerRef player) || !FARMLAND.equals(e.block().type())) {
      return;
    }
    Long at = landedAt.get(player.uuid());
    if (at != null && AgilityMoves.now() - at <= getConfig().trampleGuardTicks) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || e.isCancelled()) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    PlayerRef player = use.player();
    Id landed = player.world().blockAt(player.location()).relative(BlockFace.DOWN).type();
    cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).id("block", landed).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.CLOUD, 8, 0.4D)
        .sound(Sounds.BLOCK_GRASS_BREAK, 0.8F, 0.8F));
    return Outcome.INSTANT;
  }

  private static boolean soft(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    return SOFT.contains(feet.type()) || SOFT.contains(feet.relative(BlockFace.DOWN).type()) || feet.state().maxAge() > 0;
  }

  @ConfigDescription("Untouchable rolls longer falls on soft plant ground, and crops you land on are not trampled.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much longer a fall Untouchable rolls on soft plant ground at levels 1, 2 and 3, as a share.", impact = "Higher values roll longer drops into fields.")
    double[] longerByLevel = {0.25D, 0.4D, 0.6D};
    @ConfigDoc(value = "Ticks after a landing that farmland is kept from trampling.", impact = "Higher values guard the crops longer.")
    long trampleGuardTicks = 10L;
  }
}
