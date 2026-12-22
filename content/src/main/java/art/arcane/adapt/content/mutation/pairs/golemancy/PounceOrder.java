package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.golemancy.GolemLeap;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Golemancy leading Agility, second ability: an air dash at a hostile creature sends every following or guarding golem
 * of yours leaping onto it. Each landing hits much harder than the golem's punch and slows the mobs around it. On a
 * mutated Agility line the air dash is Skyrunner's, which holds Air Dash.
 */
public final class PounceOrder extends PairAbility<PounceOrder.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id CRACKED = Id.minecraft("cracked_stone_bricks");
  private static final Id BIG_FALL = Id.minecraft("entity.player.big_fall");
  private final Golems.Cooldowns golems = new Golems.Cooldowns();
  private Subscription dashHook = Subscription.NONE;

  public PounceOrder(MutationSlot slot) {
    super(slot, Config.class, CRACKED);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lookRangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().landingBonusByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().slowMillisByLevel, level), 1), 3);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    dashHook = Skyrunner.onDash(this::dashed);
  }

  @Override
  public void unregister() {
    dashHook.cancel();
    golems.clear();
    super.unregister();
  }

  void dashed(PlayerRef player) {
    int level = getActiveLevel(player);
    LivingRef target = level <= 0 ? null : sighted(player, byLevel(getConfig().lookRangeByLevel, level));
    if (target != null) {
      fire(player, target, target.location(), false);
    }
  }

  /** The first hostile creature on the player's look within {@code range}, not behind a block. */
  private static @Nullable LivingRef sighted(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    RayHit hit = player.world().rayTrace(eye.position(), eye.direction(), range, false, 0.4D,
        (EntityRef entity) -> entity instanceof LivingRef living && !(living instanceof PlayerRef) && !living.isDead()
            && (living.has(EntityTrait.ENEMY) || living.has(EntityTrait.MONSTER)));
    return hit != null && hit.entity() instanceof LivingRef living ? living : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target) || target instanceof PlayerRef || !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    long cooldown = byLevel(getConfig().golemCooldownMillisByLevel, use.level());
    List<GolemHandle> crew = Golems.near(player, getConfig().golemRadius,
        (GolemHandle h) -> onDuty(h) && golems.ready(h.id(), now));
    if (crew.isEmpty()) {
      return Outcome.MISSED;
    }
    int level = use.level();
    for (GolemHandle golem : crew) {
      golems.start(golem.id(), now, cooldown);
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> {
        GolemancyRuntime.brain(body).ifPresent((GolemBrain brain) ->
            brain.command(target, now + getConfig().sicHoldMillis));
        body.setTarget(target);
        if (clearArc(body, target)) {
          AccentPort.current().play(body, AccentPort.Accent.CROUCH);
          AdaptApi.scheduler().runEntity(body, () -> leap(player, golem, target, level), getConfig().crouchTicks);
        }
      });
    }
    HudStatus.cooldown(player, this, cooldown);
    return Outcome.QUIET;
  }

  private void leap(PlayerRef player, GolemHandle golem, LivingRef target, int level) {
    MobRef body = golem.entity();
    if (!target.isValid() || target.isDead() || !body.location().sameWorld(target.location())) {
      return;
    }
    Vec3 back = body.location().position().subtract(target.location().position()).withY(0D);
    Loc to = back.lengthSquared() < 1.0E-6D ? target.location()
        : target.location().add(back.normalize().multiply(getConfig().landShortBlocks));
    if (!GolemLeap.leap(golem, to, getConfig().apex, (GolemHandle landed) -> slam(player, landed, target, level))) {
      return;
    }
    cue(body.location(), new FxCue(GolemancyDeclarations.CUE_POUNCE_ORDER, FxArgs.builder()
            .vector("toward", to.position()).flag("landing", false).flag("frost", golem.body() == GolemBody.FROST).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.CLOUD, 6, 0.3D)
            .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.8F, 0.9F));
  }

  /** The landing: a heavy hit on the creature and half of it with a slow on the mobs beside it. */
  private void slam(PlayerRef player, GolemHandle golem, LivingRef target, int level) {
    MobRef body = golem.entity();
    Loc landing = body.location();
    if (!target.isValid() || target.isDead() || !landing.sameWorld(target.location())
        || landing.distanceSquared(target.location()) > getConfig().hitReach * getConfig().hitReach) {
      return;
    }
    boolean frost = golem.body() == GolemBody.FROST;
    double hit = attack(body) * (1D + byLevel(getConfig().landingBonusByLevel, level));
    if (frost) {
      for (int shot = 0; shot < getConfig().snowballBurst; shot++) {
        AdaptApi.scheduler().runEntity(body, () -> {
          if (target.isValid() && !target.isDead()) {
            body.rangedAttack(target);
          }
        }, (long) shot * getConfig().snowballGapTicks);
      }
    } else if (TargetRules.harmable(this, player, target)) {
      target.damage(hit, body);
    }
    int slowTicks = (int) Math.max(1L, byLevel(getConfig().slowMillisByLevel, level) / 50L);
    double radius = getConfig().splashRadius;
    WorldRef world = landing.world();
    for (EntityRef entity : world.nearbyEntities(landing.position(), radius, radius, radius)) {
      if (entity == target || !(entity instanceof LivingRef mob) || mob instanceof PlayerRef || mob.isDead()
          || TargetRules.claimed(mob) || mob.location().distanceSquared(landing) > radius * radius
          || !TargetRules.harmable(this, player, mob)) {
        continue;
      }
      if (!frost) {
        mob.damage(hit * getConfig().splashShare, body);
      }
      mob.addEffect(EffectInstance.of(SLOWNESS, slowTicks, getConfig().slowAmplifier));
    }
    cue(landing, new FxCue(GolemancyDeclarations.CUE_POUNCE_ORDER, FxArgs.builder()
            .vector("toward", target.location().position()).flag("landing", true).flag("frost", frost).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .ring(Particles.blockCrack(AdaptApi.platform().host().items().blockState(CRACKED)), radius * 0.6D, 12, 0.1D)
            .sound(BIG_FALL, 0.5F, 0.8F));
  }

  /** Whether the golem has the headroom and a clear line to leap onto the target; a roof or a wall makes it walk. */
  private boolean clearArc(MobRef body, LivingRef target) {
    WorldRef world = body.world();
    Vec3 top = body.location().position().add(0D, body.height(), 0D);
    Vec3 over = target.location().position().add(0D, target.height() + 0.5D, 0D);
    Vec3 line = over.subtract(top);
    double headroom = getConfig().apex + 1D;
    return world.rayTraceBlock(top, Vec3.UP, headroom, false) == null
        && world.rayTraceBlock(over.add(0D, -0.5D, 0D), Vec3.UP, headroom, false) == null
        && (line.lengthSquared() < 1.0E-6D || world.rayTraceBlock(top, line.normalize(), line.length(), false) == null);
  }

  private double attack(MobRef body) {
    return body.hasAttribute(Attributes.ATTACK_DAMAGE) ? body.attributeValue(Attributes.ATTACK_DAMAGE) : getConfig().unarmedAttack;
  }

  private static boolean onDuty(GolemHandle handle) {
    return handle.state().mode() == GolemMode.FOLLOW || Golems.runs(handle, GolemCoreType.GUARDIAN);
  }

  @ConfigDescription("Air dash at a hostile creature and your following and guarding golems leap onto it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks along your look a dash finds its creature within, at levels 1, 2 and 3.", impact = "Higher values pounce on farther creatures.")
    double[] lookRangeByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Extra damage of a golem's landing over its punch at levels 1, 2 and 3. 0.5 is 50% more.", impact = "Higher values hit harder.")
    double[] landingBonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long the mobs beside a landing are slowed at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep them slow longer.")
    long[] slowMillisByLevel = {1_000L, 1_500L, 2_000L};
    @ConfigDoc(value = "Time each golem waits between two pounces at levels 1, 2 and 3, in milliseconds.", impact = "Lower values pounce more often.")
    long[] golemCooldownMillisByLevel = {12_000L, 10_000L, 8_000L};
    @ConfigDoc(value = "Blocks from you within which your golems answer the dash.", impact = "Higher values bring golems from farther away.")
    double golemRadius = 24D;
    @ConfigDoc(value = "Blocks around a landing within which mobs take the splash and the slow.", impact = "Higher values hit more mobs.")
    double splashRadius = 2.5D;
    @ConfigDoc(value = "Share of the landing hit the mobs beside it take.", impact = "Higher values hurt the crowd more.")
    double splashShare = 0.5D;
    @ConfigDoc(value = "Slowness amplifier of the splash; 1 is Slowness II.", impact = "Higher values slow harder.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "How long the creature stays the golems' target, in milliseconds.", impact = "Higher values keep them on it longer.")
    long sicHoldMillis = 10_000L;
    @ConfigDoc(value = "Ticks a golem crouches before it leaps.", impact = "Higher values give the creature more warning.")
    int crouchTicks = 2;
    @ConfigDoc(value = "Blocks above the higher end a golem's leap peaks at.", impact = "Higher values leap on taller arcs.")
    double apex = 2.5D;
    @ConfigDoc(value = "Blocks short of the creature, on the golem's side, a leap aims to land.", impact = "Higher values land farther from it.")
    double landShortBlocks = 0.8D;
    @ConfigDoc(value = "Blocks from the creature within which a landed golem still strikes it.", impact = "Higher values forgive short landings.")
    double hitReach = 3D;
    @ConfigDoc(value = "Attack of a golem body with no attack of its own.", impact = "Higher values hit harder with such bodies.")
    double unarmedAttack = 4D;
    @ConfigDoc(value = "Snowballs a frost golem throws point blank as it lands.", impact = "Higher values knock the creature about more.")
    int snowballBurst = 3;
    @ConfigDoc(value = "Ticks between a frost golem's landing snowballs.", impact = "Lower values throw the burst faster.")
    int snowballGapTicks = 2;
  }
}
