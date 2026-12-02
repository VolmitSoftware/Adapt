package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Seaborne, first ability: sneaking in water veils you, so mobs within reach do not see you even when
 * they look at you; only a mob watching from farther out still does. From level 3 guardians and drowned cannot target
 * you at all while you stay down.
 */
public final class BelowTheSurface extends PairAbility<BelowTheSurface.Config> {
  private static final Set<Id> AQUATIC = Set.of(Id.minecraft("guardian"), Id.minecraft("elder_guardian"),
      Id.minecraft("drowned"));

  private final Map<UUID, Long> nextCheck = new ConcurrentHashMap<>();
  private final Cover cover = new Cover();

  public BelowTheSurface(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hiddenWithinByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || !AQUATIC.contains(e.entity().type()) || !submerged(player)) {
      return;
    }
    if (getActiveLevel(player) >= getConfig().aquaticFromLevel) {
      StealthKit.refuseTarget(e, player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!submerged(player)) {
      cover.release(player);
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextCheck.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextCheck.put(player.uuid(), now + getConfig().checkMillis);
    int level = getActiveLevel(player);
    double within = byLevel(getConfig().hiddenWithinByLevel, level);
    if (level <= 0 || Cover.watched(player, within, Math.max(within, getConfig().watchRadius))) {
      cover.release(player);
      return;
    }
    if (!cover.holds(player.uuid())) {
      fire(player, null, player.location(), false);
    } else {
      cover.hold(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      cover.release(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    nextCheck.remove(e.player().uuid());
    cover.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    cover.hold(player);
    cue(player.eyeLocation(), FxCue.of(StealthDeclarations.cue("veil_enter")), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.BUBBLE, 6, 0.3D));
    return Outcome.INSTANT;
  }

  private static boolean submerged(PlayerRef player) {
    return player.isSneaking() && player.isInWater();
  }

  @Override
  public void unregister() {
    nextCheck.clear();
    cover.clear();
    super.unregister();
  }

  @ConfigDescription("Sneaking in water hides you from mobs within reach even when they look at you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Mobs within this many blocks do not see you while you sneak in water, at levels 1, 2 and 3.", impact = "Higher values hide you from more mobs.")
    double[] hiddenWithinByLevel = {8D, 16D, 24D};
    @ConfigDoc(value = "Farthest a watching mob can be and still see you, in blocks.", impact = "Lower values hide you more easily.")
    double watchRadius = 24D;
    @ConfigDoc(value = "Level from which guardians and drowned cannot target you while you stay down.", impact = "Lower values unlock it sooner.")
    int aquaticFromLevel = 3;
    @ConfigDoc(value = "Time between two checks for watchers while you stay down, in milliseconds.", impact = "Lower values react faster but scan more.")
    long checkMillis = 250L;
  }
}
