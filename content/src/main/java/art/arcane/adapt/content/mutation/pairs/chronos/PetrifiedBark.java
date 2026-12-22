package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Axes, third ability: a Sundering Cleave swing that bites into three or more creatures hardens your
 * bark into absorption hearts that stack toward a ceiling and fade six seconds after the last grant, and each
 * creature it cleaved has its next attack held back for a second.
 */
public final class PetrifiedBark extends PairAbility<PetrifiedBark.Config> {
  static final Id CUE = Id.adapt("chronos/petrified_bark");
  static final Id HOLD_CUE = Id.adapt("chronos/petrified_bark_hold");
  private static final Id OAK = Id.minecraft("oak_wood");
  private static final double POINTS_PER_HEART = 2D;

  private final Map<UUID, Grant> grants = new ConcurrentHashMap<>();
  private final Map<UUID, Hold> holds = new ConcurrentHashMap<>();

  public PetrifiedBark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_wood"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
    AxesKit.onCleave(this, (PlayerRef player, SunderingCleave.Cleave cleave) -> {
      if (getActiveLevel(player) > 0) {
        fire(player, null, player.location(), false, cleave);
      }
    });
  }

  /** The absorption points a player holds from this ability and the tick of the grant that ends them. */
  private record Grant(double points, long stamp) {
  }

  /** One cleaved creature: whose bark holds it, until when its next attack is held, and when the held attack frees. */
  private record Hold(UUID owner, long windowEnd, long releaseAt) {
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().heartsByLevel, level), 1);
    statLore(v, byLevel(getConfig().maxHeartsByLevel, level), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    SunderingCleave.Cleave cleave = context(SunderingCleave.Cleave.class);
    PlayerRef player = use.player();
    if (cleave == null) {
      return Outcome.MISSED;
    }
    List<LivingRef> struck = new ArrayList<>(cleave.arcTargets());
    struck.add(0, cleave.primary());
    int counted = 0;
    for (LivingRef target : struck) {
      if (!target.uuid().equals(player.uuid()) && !Mutations.farmed(player, target)) {
        counted++;
      }
    }
    if (counted < getConfig().minimumTargets) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double ceiling = byLevel(getConfig().maxHeartsByLevel, level) * POINTS_PER_HEART;
    double held = Math.min(ceiling, player.absorption());
    double target = Math.min(ceiling, held + byLevel(getConfig().heartsByLevel, level) * POINTS_PER_HEART);
    PairAbsorption.set(this, player, target);
    long now = AdaptApi.clock().tick();
    Grant previous = grants.get(player.uuid());
    double own = Math.min(ceiling, (previous == null ? 0D : previous.points()) + (target - held));
    grants.put(player.uuid(), new Grant(own, now));
    long ticks = getConfig().lastsTicks;
    ChronosFidelity.layer(player, ChronosFidelity.BARK_LAYER, (int) Math.round(target), null, (int) ticks);
    AdaptApi.scheduler().runEntity(player, () -> expire(player, now), ticks, () -> grants.remove(player.uuid()));
    for (LivingRef creature : struck) {
      if (!creature.uuid().equals(player.uuid())) {
        hold(player, creature, now);
      }
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    swirl(player, target);
    return Outcome.QUIET;
  }

  private void hold(PlayerRef player, LivingRef creature, long now) {
    if (holds.size() >= getConfig().maxHeld) {
      holds.values().removeIf((Hold hold) -> hold.windowEnd() < now);
    }
    if (holds.size() >= getConfig().maxHeld) {
      return;
    }
    holds.put(creature.uuid(), new Hold(player.uuid(), now + getConfig().attackWindowTicks, 0L));
    cue(creature.location().add(0D, creature.height() * 0.5D, 0D), new FxCue(HOLD_CUE,
        FxArgs.builder().integer("ticks", (int) getConfig().holdTicks).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx.particle(Particles.dust(SkillMaterial.AXES_STEEL, 0.8F), 4, 0.3D, 0.4D, 0.3D, 0.05D, 0D));
  }

  /** The held creature's first attack inside its window is cancelled, and so is each attack for the hold after it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (holds.isEmpty() || e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK
        || !(e.entity() instanceof PlayerRef victim)) {
      return;
    }
    Hold hold = holds.get(e.damager().uuid());
    if (hold == null || !hold.owner().equals(victim.uuid())) {
      return;
    }
    long now = AdaptApi.clock().tick();
    if (hold.releaseAt() > 0L && now >= hold.releaseAt()) {
      holds.remove(e.damager().uuid(), hold);
      return;
    }
    if (hold.releaseAt() == 0L) {
      if (now > hold.windowEnd()) {
        holds.remove(e.damager().uuid(), hold);
        return;
      }
      holds.put(e.damager().uuid(), new Hold(hold.owner(), hold.windowEnd(), now + getConfig().holdTicks));
    }
    e.setCancelled(true);
  }

  private void expire(PlayerRef player, long stamp) {
    Grant grant = grants.get(player.uuid());
    if (grant == null || grant.stamp() != stamp) {
      return;
    }
    grants.remove(player.uuid(), grant);
    double absorption = player.absorption();
    PairAbsorption.set(this, player, Math.max(0D, absorption - Math.min(absorption, grant.points())));
  }

  /** Bark and amethyst flakes turn once around the player. */
  private void swirl(PlayerRef player, double points) {
    Loc center = player.location().add(0D, 1D, 0D);
    cue(center, new FxCue(CUE, FxArgs.builder().number("points", points).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK)), 12, 0.4D, 0.7D, 0.4D, 0.02D, 0D)
        .particle(Particles.dust(SkillMaterial.CHRONOS_AMETHYST, 0.8F), 8, 0.4D, 0.7D, 0.4D, 0.05D, 0D)
        .sound(Sounds.BLOCK_WOOD_PLACE, 0.7F, 0.6F)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.5F, 0.8F));
  }

  private void forget(UUID player) {
    grants.remove(player);
    holds.values().removeIf((Hold hold) -> hold.owner().equals(player));
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    holds.values().removeIf((Hold hold) -> hold.owner().equals(e.player().uuid()));
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget(e.player().uuid());
  }

  @Override
  public void unregister() {
    grants.clear();
    holds.clear();
    super.unregister();
  }

  @ConfigDescription("A Sundering Cleave swing that hits three or more creatures hardens your bark into absorption hearts and holds back their next attack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Absorption hearts one qualifying swing grants at levels 1, 2 and 3.", impact = "Higher values shield more per swing.")
    int[] heartsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Most absorption hearts the swings can stack at levels 1, 2 and 3.", impact = "Higher values raise the ceiling of the shield.")
    int[] maxHeartsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Fewest creatures, not counting farmed ones, a swing must hit to harden the bark.", impact = "Lower values trigger in smaller fights.")
    int minimumTargets = 3;
    @ConfigDoc(value = "Ticks the absorption lasts after the last grant.", impact = "Higher values keep the shield up longer between swings.")
    long lastsTicks = 120L;
    @ConfigDoc(value = "Ticks after the swing in which a cleaved creature's first attack is held back.", impact = "Higher values hold attacks that come later.")
    long attackWindowTicks = 40L;
    @ConfigDoc(value = "Ticks a held creature's attacks are cancelled once the first one is caught.", impact = "Higher values delay the blows longer.")
    long holdTicks = 20L;
    @ConfigDoc(value = "Most creatures tracked for a held attack at once.", impact = "Higher values cover bigger crowds at a small memory cost.")
    int maxHeld = 256;

    public Config() {
      cooldownMillisByLevel = new long[]{4000L, 4000L, 4000L};
    }
  }
}
