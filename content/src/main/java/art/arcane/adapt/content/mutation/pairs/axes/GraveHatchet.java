package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Trag'Oul, second ability: a thrown axe that kills bounces off the corpse into the nearest other hostile
 * mob for half its damage, aimed as Corpse Lances aims.
 */
public final class GraveHatchet extends PairAbility<GraveHatchet.Config> {
  /** Ticks between one bounce leaving and the next, and between a bounce leaving and its hit landing. */
  static final int BOUNCE_TICKS = 2;
  private static final ParticleSpec BLOOD_DUST = Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.6F);
  private final Map<UUID, Throw> throwsAt = new ConcurrentHashMap<>();

  public GraveHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/grave_hatchet"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bounceRangeByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().bouncesByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (!(impact.hitEntity() instanceof LivingRef target) || getActiveLevel(player) <= 0
        || throwsAt.size() >= getConfig().maxTracked) {
      return;
    }
    throwsAt.put(target.uuid(), new Throw(player.uuid(), impact.axeType(),
        System.currentTimeMillis() + getConfig().killWindowMillis));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Throw thrown = throwsAt.remove(e.entity().uuid());
    if (thrown == null || thrown.until() < System.currentTimeMillis()) {
      return;
    }
    PlayerRef player = AdaptApi.platform().host().player(thrown.thrower());
    if (player != null && player.isOnline()) {
      fire(player, e.entity(), e.entity().location(), false, thrown);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Throw thrown = context(Throw.class);
    Loc from = use.at();
    if (thrown == null || from == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double damage = AxeThrow.meleeBaseDamage(thrown.axe()) * getConfig().damageShare;
    double range = byLevel(getConfig().bounceRangeByLevel, use.level());
    Set<UUID> struck = new HashSet<>();
    struck.add(use.target() == null ? player.uuid() : use.target().uuid());
    int bounces = 0;
    for (int i = 0; i < byLevel(getConfig().bouncesByLevel, use.level()); i++) {
      LivingRef next = nearestHostile(player, from, range, struck);
      if (next == null) {
        break;
      }
      struck.add(next.uuid());
      boolean kills = next.health() <= damage;
      Loc start = from.add(0D, 0.5D, 0D);
      Loc end = next.location().add(0D, next.height() * 0.5D, 0D);
      int leaves = bounces * BOUNCE_TICKS;
      if (leaves == 0) {
        ricochet(player, start, end);
      } else if (!AdaptApi.scheduler().runEntity(player, () -> ricochet(player, start, end), leaves)) {
        ricochet(player, start, end);
      }
      if (!AdaptApi.scheduler().runEntity(next, () -> AbilityDamage.deal(next, damage, player), leaves + BOUNCE_TICKS)) {
        AdaptApi.scheduler().runEntity(next, () -> AbilityDamage.deal(next, damage, player));
      }
      bounces++;
      if (!kills) {
        break;
      }
      from = next.location();
    }
    return bounces > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private LivingRef nearestHostile(PlayerRef player, Loc from, double range, Set<UUID> struck) {
    return AxesKit.around(player, from, range).stream()
        .filter((LivingRef candidate) -> !struck.contains(candidate.uuid()) && candidate.has(EntityTrait.ENEMY)
            && canDamageTarget(player, candidate))
        .min(Comparator.comparingDouble((LivingRef candidate) -> candidate.location().distanceSquared(from)))
        .orElse(null);
  }

  @Override
  public void unregister() {
    throwsAt.clear();
    super.unregister();
  }

  private record Throw(UUID thrower, Id axe, long until) {
  }

  /** One bounce leaving {@code start} for the next hostile's chest at {@code end}. */
  private void ricochet(PlayerRef player, Loc start, Loc end) {
    Vec3 offset = end.position().subtract(start.position());
    Fx.cue(this, start, new FxCue(AxesDeclarations.CUE_GRAVE_RICOCHET, FxArgs.builder()
            .number("x", offset.x()).number("y", offset.y()).number("z", offset.z()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .line(BLOOD_DUST, offset.x(), offset.y(), offset.z(), 6)
            .particle(BLOOD_DUST, 4, offset.x(), offset.y(), offset.z(), 0.1D, 0D));
  }

  @ConfigDescription("A thrown axe that kills bounces off the corpse into the nearest other hostile mob for half damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the corpse a bounce seeks a hostile mob in at levels 1, 2 and 3.", impact = "Higher values reach farther mobs.")
    double[] bounceRangeByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Most bounces per kill at levels 1, 2 and 3; a bounce that kills may bounce again.", impact = "Higher values chain further.")
    int[] bouncesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the axe's melee damage each bounce deals.", impact = "Higher values make bounces hurt more.")
    double damageShare = 0.5D;
    @ConfigDoc(value = "Milliseconds after the hit a death still counts as the throw's kill.", impact = "Raise it if kills by the throw are missed.")
    long killWindowMillis = 1_000L;
    @ConfigDoc(value = "Most struck mobs remembered at once.", impact = "Lower values bound memory in big fights.")
    int maxTracked = 256;
  }
}
