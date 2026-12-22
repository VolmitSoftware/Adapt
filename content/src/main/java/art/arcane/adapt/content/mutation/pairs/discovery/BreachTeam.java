package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.adaptation.golemancy.GolemMending;
import art.arcane.adapt.content.adaptation.golemancy.GolemOverseer;
import art.arcane.adapt.content.golem.GolemCombat;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/**
 * Discovery leading Golemancy, second ability: walking into a structure you have not stood in for a while sends your
 * following combat golems in first. For the clear they hit harder, take less, cannot be shoved, charge the nearest
 * hostile inside the structure and draw the defenders onto themselves, and a golem that falls there drops its Shattered
 * Core at your feet.
 */
public final class BreachTeam extends PairAbility<BreachTeam.Config> {
  static final Id CUE = Id.adapt("discovery/breach_team");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final String DAMAGE_SLOT = "breach-damage";
  private static final String KNOCKBACK_SLOT = "breach-knockback";

  private final StructureEntries entries = new StructureEntries(playerState());
  private final Map<UUID, Breach> breaches = playerState();
  private final BiFunction<GolemHandle, Loc, Loc> relocate = this::coreAtOwner;

  public BreachTeam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
    setInterval(500);
    GolemMending.onCoreDrop(relocate);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(durationMillis(level), 0), 1);
    statLore(v, "+" + Format.pc(damageBonus(level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> enter(player));
      }
    }
    for (Map.Entry<UUID, Breach> entry : breaches.entrySet()) {
      PlayerRef owner = AdaptApi.platform().host().player(entry.getKey());
      Breach breach = entry.getValue();
      if (owner == null || !owner.isOnline()) {
        breaches.remove(entry.getKey(), breach);
        release(breach);
        continue;
      }
      for (Member member : List.copyOf(breach.members().values())) {
        AdaptApi.scheduler().runEntity(member.body(), () -> step(owner, breach, member, now));
      }
    }
  }

  private void enter(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    GeneratedStructure structure = entries.entered(player, AdaptApi.clock().millis(), getConfig().revisitMillis);
    if (structure != null) {
      fire(player, null, player.location(), false, structure);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GeneratedStructure structure = context(GeneratedStructure.class);
    PlayerRef player = use.player();
    int level = use.level();
    if (structure == null) {
      return Outcome.MISSED;
    }
    List<GolemHandle> golems = following(player);
    if (golems.isEmpty()) {
      return Outcome.MISSED;
    }
    release(breaches.remove(player.uuid()));
    long now = AdaptApi.clock().millis();
    Breach breach = new Breach(structure.bounds(), player.location().world().uid(), now + durationMillis(level),
        now + getConfig().tauntMillis, new ConcurrentHashMap<>());
    breaches.put(player.uuid(), breach);
    long ticks = Math.max(1L, durationMillis(level) / 50L);
    boolean first = true;
    for (GolemHandle golem : golems) {
      MobRef body = golem.entity();
      if (body == null) {
        continue;
      }
      breach.members().put(golem.id(), new Member(golem, body));
      AdaptAttributeService.get().applyTimed(body, getId().toString(), DAMAGE_SLOT, Attributes.ATTACK_DAMAGE,
          damageBonus(level), AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
      AdaptAttributeService.get().applyTimed(body, getId().toString(), KNOCKBACK_SLOT, Attributes.KNOCKBACK_RESISTANCE,
          getConfig().knockbackResistance, AttributeOperation.ADD_VALUE, ticks);
      body.addEffect(EffectInstance.of(RESISTANCE, (int) ticks, resistance(level)));
      stamp(player, body, first);
      first = false;
    }
    addStat(player, "discovery.breach-team.breaches", 1);
    return Outcome.QUIET;
  }

  private List<GolemHandle> following(PlayerRef player) {
    GolemOverseer overseer = owned(GolemOverseer.ID, GolemOverseer.class);
    List<GolemHandle> golems = overseer != null ? overseer.following(player, getConfig().followRadius)
        : PairGolems.near(player, getConfig().followRadius, getConfig().maxGolems, (GolemHandle handle) ->
            handle.mode() == GolemMode.FOLLOW && handle.body().fights() && GolemCombat.enabled(handle));
    return golems.size() > getConfig().maxGolems ? golems.subList(0, getConfig().maxGolems) : golems;
  }

  private void stamp(PlayerRef player, MobRef body, boolean sound) {
    FxArgs args = FxArgs.builder().integer("ticks", getConfig().trailTicks).number("height", body.height())
        .flag("sound", sound).build();
    cue(body, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.particle(Particles.CRIT, 4, 0D, 0.1D, 0D, 0.4D, 0.02D);
      fx.dustBurst(SkillMaterial.GOLEMANCY_IRON, 4, 0.4D, 0.7F);
      if (sound) {
        fx.sound(Sounds.BLOCK_ANVIL_LAND, 0.25F, 1.3F);
      }
      GolemFx.part(this, player, body.location(), PackLook.SHOCK_RING, SkillMaterial.GOLEMANCY_IRON, 2.4D, 8);
    });
  }

  private void step(PlayerRef owner, Breach breach, Member member, long now) {
    MobRef body = member.body();
    if (now >= breach.until() || !body.isValid() || body.isDead() || !inside(breach, body.location())) {
      end(breach, member);
      return;
    }
    if (now < breach.tauntUntil()) {
      taunt(owner, body);
    }
    charge(owner, breach, member, now);
  }

  private void taunt(PlayerRef owner, MobRef body) {
    double radius = getConfig().tauntRadius;
    int drawn = 0;
    for (EntityRef near : body.nearbyEntities(radius, radius, radius)) {
      if (near instanceof MobRef mob && !(near instanceof PlayerRef) && mob.has(EntityTrait.ENEMY) && !mob.isDead()
          && (mob.target() == null || !mob.target().uuid().equals(body.uuid()))
          && !TargetRules.isAlly(owner, mob) && !TargetRules.claimed(mob)) {
        mob.setTarget(body);
        if (drawn++ < ACCENT_CAP) {
          fx(mob.location(), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
              .particle(Particles.ANGRY_VILLAGER, 1, 0D, mob.height() * 0.9D, 0D, 0.1D, 0D);
        }
      }
    }
  }

  private void charge(PlayerRef owner, Breach breach, Member member, long now) {
    MobRef body = member.body();
    double radius = getConfig().chargeRadius;
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef near : body.nearbyEntities(radius, radius, radius)) {
      if (!(near instanceof LivingRef living) || near instanceof PlayerRef || !living.has(EntityTrait.ENEMY)
          || living.isDead() || !inside(breach, living.location()) || !TargetRules.harmable(this, owner, living)) {
        continue;
      }
      double distance = living.location().distanceSquared(body.location());
      if (distance < best) {
        best = distance;
        nearest = living;
      }
    }
    if (nearest == null) {
      return;
    }
    boolean changed = member.lastTarget() == null || !member.lastTarget().equals(nearest.uuid());
    if (!changed && now - member.lastOrder() < getConfig().reorderMillis) {
      return;
    }
    GolemOverseer overseer = owned(GolemOverseer.ID, GolemOverseer.class);
    if (overseer != null && overseer.order(member.golem(), nearest)) {
      member.ordered(nearest.uuid(), now);
    }
  }

  private void end(Breach breach, Member member) {
    breach.members().remove(member.golem().id());
    unbuff(member.body());
  }

  private void unbuff(MobRef body) {
    AdaptAttributeService.get().remove(body, getId().toString(), DAMAGE_SLOT, Attributes.ATTACK_DAMAGE);
    AdaptAttributeService.get().remove(body, getId().toString(), KNOCKBACK_SLOT, Attributes.KNOCKBACK_RESISTANCE);
    body.removeEffect(RESISTANCE);
  }

  private void release(@Nullable Breach breach) {
    if (breach != null) {
      for (Member member : breach.members().values()) {
        unbuff(member.body());
      }
      breach.members().clear();
    }
  }

  private @Nullable Loc coreAtOwner(GolemHandle golem, Loc at) {
    Breach breach = golem.owner() == null ? null : breaches.get(golem.owner());
    PlayerRef owner = breach == null ? null : AdaptApi.platform().host().player(golem.owner());
    if (breach == null || owner == null || !owner.isOnline() || !breach.members().containsKey(golem.id())
        || !inside(breach, at)) {
      return null;
    }
    Loc feet = owner.location();
    return feet.sameWorld(at) ? feet : null;
  }

  private static boolean inside(Breach breach, Loc at) {
    return at.world() != null && breach.world().equals(at.world().uid())
        && DiscoveryStructures.contains(breach.bounds(), at.x(), at.y(), at.z());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    release(breaches.remove(e.player().uuid()));
  }

  @Override
  public void unregister() {
    GolemMending.clearCoreDrop(relocate);
    breaches.values().forEach(this::release);
    breaches.clear();
    super.unregister();
  }

  long durationMillis(int level) {
    return Math.max(0L, byLevel(getConfig().durationMillisByLevel, level));
  }

  double damageBonus(int level) {
    return Math.max(0D, byLevel(getConfig().damageBonusByLevel, level));
  }

  int resistance(int level) {
    return Math.max(0, byLevel(getConfig().resistanceByLevel, level));
  }

  private record Breach(Box bounds, UUID world, long until, long tauntUntil, Map<UUID, Member> members) {
  }

  private static final class Member {
    private final GolemHandle golem;
    private final MobRef body;
    private UUID lastTarget;
    private long lastOrder;

    Member(GolemHandle golem, MobRef body) {
      this.golem = golem;
      this.body = body;
    }

    GolemHandle golem() {
      return golem;
    }

    MobRef body() {
      return body;
    }

    @Nullable UUID lastTarget() {
      return lastTarget;
    }

    long lastOrder() {
      return lastOrder;
    }

    void ordered(UUID target, long at) {
      lastTarget = target;
      lastOrder = at;
    }
  }

  @ConfigDescription("Entering a new structure sends your following golems in stronger, drawing the defenders, with their cores landing at your feet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the breach lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the golems charged longer.")
    long[] durationMillisByLevel = {30_000L, 45_000L, 60_000L};
    @ConfigDoc(value = "Attack damage golems gain at levels 1, 2 and 3, as a share.", impact = "Higher values make golems hit harder.")
    double[] damageBonusByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Resistance level golems gain at levels 1, 2 and 3, from 0 (Resistance I).", impact = "Higher values make golems take less damage.")
    int[] resistanceByLevel = {0, 0, 1};
    @ConfigDoc(value = "Knockback resistance golems gain, from 0 to 1.", impact = "At 1 golems cannot be shoved.")
    double knockbackResistance = 1D;
    @ConfigDoc(value = "How long hostile mobs near a golem switch their target to it, in milliseconds.", impact = "Higher values draw the defenders longer.")
    long tauntMillis = 5_000L;
    @ConfigDoc(value = "How near a golem a hostile mob must be to switch its target to it, in blocks.", impact = "Higher values draw more defenders.")
    double tauntRadius = 8D;
    @ConfigDoc(value = "How far from you a following golem still joins the breach, in blocks.", impact = "Higher values reach golems farther behind.")
    double followRadius = 32D;
    @ConfigDoc(value = "Most golems that join a breach.", impact = "Lower values bound the work per entry.")
    int maxGolems = 8;
    @ConfigDoc(value = "How far a golem looks for a hostile to charge, in blocks.", impact = "Higher values send golems at farther rooms.")
    double chargeRadius = 24D;
    @ConfigDoc(value = "How long before a golem is sent again at the same hostile, in milliseconds.", impact = "Lower values keep the order fresher.")
    long reorderMillis = 4_000L;
    @ConfigDoc(value = "How long a structure stays visited after you leave it, in milliseconds.", impact = "Higher values stop re-entry from repeating the breach.")
    long revisitMillis = 300_000L;
    @ConfigDoc(value = "How long each golem's charge trail draws, in ticks.", impact = "Higher values keep the trail longer.")
    int trailTicks = 60;
  }
}
