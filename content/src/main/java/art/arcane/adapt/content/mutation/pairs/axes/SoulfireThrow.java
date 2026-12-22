package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Axes leading Nether, second ability: a Worldsplitter throw that lands on a block or creature leaves a circle of soul
 * fire. Creatures inside take soul-fire damage that fire immunity and Fire Resistance do not stop; players inside take
 * ordinary fire damage instead; the thrower standing in it gets Fire Resistance and Speed. One circle per player, and
 * no fire block is ever placed.
 */
public final class SoulfireThrow extends PairAbility<SoulfireThrow.Config> {
  static final int PERIOD_TICKS = 10;
  private static final int TICKS_PER_SECOND = 20;
  private static final Id IN_FIRE = Id.minecraft("in_fire");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id SPEED = Id.minecraft("speed");

  private final Map<UUID, Patch> patches = playerState();

  public SoulfireThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/soulfire_throw"), this::impact);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().dpsByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null && !e.isCancelled()) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (getActiveLevel(player) <= 0 || impact.hitBlock() == null && impact.hitEntity() == null) {
      return;
    }
    Loc at = impact.hitEntity() != null ? impact.hitEntity().location() : impact.at();
    fire(player, null, at, false, impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact impact = context(AxesKit.Impact.class);
    if (impact == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Loc center = use.center();
    Patch old = patches.remove(player.uuid());
    if (old != null) {
      old.end();
    }
    int ticks = byLevel(getConfig().secondsByLevel, level) * TICKS_PER_SECOND;
    Patch patch = new Patch(player, center, byLevel(getConfig().radiusByLevel, level), level,
        AdaptApi.clock().tick() + ticks);
    patches.put(player.uuid(), patch);
    patch.task = AdaptApi.scheduler().repeatAt(center, patch::pulse, PERIOD_TICKS, PERIOD_TICKS);
    patch.pulse();
    show(player, center, patch.radius(), ticks);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "axes.soulfire-throw.circles", 1);
    return Outcome.QUIET;
  }

  /** The player's burning circle, or null. */
  @Nullable Patch patch(PlayerRef player) {
    return patches.get(player.uuid());
  }

  @Override
  public void unregister() {
    for (Patch patch : patches.values()) {
      patch.end();
    }
    patches.clear();
    super.unregister();
  }

  /** The circle lays itself on the ground: a soul-fire ring cue, a flame hoop on the pack tier, soul flames on plain. */
  private void show(PlayerRef player, Loc center, double radius, int ticks) {
    Loc ground = center.add(0D, 0.05D, 0D);
    PackScene scene = PackScene.open(this, ground, 48D, ticks + 12, FxKind.AESTHETIC, player, 1D);
    if (scene != null) {
      double size = radius * 2D / 3D;
      scene.part(PackLook.FLAME_HOOP, SkillMaterial.NETHER_SOUL, Vec3.ZERO, new Vec3(size, size, size),
          Quat.axisAngle(1F, 0F, 0F, (float) (-Math.PI / 2D)), 0.02D);
      scene.show();
      scene.later(ticks, () -> scene.end(6, 1D));
    }
    FxArgs args = FxArgs.builder().number("radius", radius).integer("ticks", ticks).build();
    cue(ground, new FxCue(AxesDeclarations.CUE_SOULFIRE_THROW, args), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> ring(fx, radius).sound(Sounds.PARTICLE_SOUL_ESCAPE, 0.9F, 0.8F)
            .sound(Sounds.BLOCK_FIRE_AMBIENT, 0.7F, 0.9F));
  }

  private static FxEmitter ring(FxEmitter fx, double radius) {
    return fx.ring(Particles.SOUL_FIRE_FLAME, radius, Math.max(12, (int) Math.round(radius * 6D)), 0.1D)
        .particle(Particles.SOUL, 2, 0D, 0.2D, 0D, radius * 0.5D, 0.01D);
  }

  /** One soul-fire circle, pulsing every {@link #PERIOD_TICKS} until it runs out or is replaced. */
  final class Patch {
    private final PlayerRef owner;
    private final Loc center;
    private final double radius;
    private final int level;
    private final long endTick;
    private volatile @Nullable TaskHandle task;
    private int pulses;
    private boolean ended;

    Patch(PlayerRef owner, Loc center, double radius, int level, long endTick) {
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.level = level;
      this.endTick = endTick;
    }

    double radius() {
      return radius;
    }

    boolean ended() {
      return ended;
    }

    synchronized void end() {
      ended = true;
      patches.remove(owner.uuid(), this);
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }

    synchronized void pulse() {
      if (ended) {
        return;
      }
      if (!owner.isOnline() || AdaptApi.clock().tick() >= endTick) {
        end();
        return;
      }
      boolean second = pulses % (TICKS_PER_SECOND / PERIOD_TICKS) == 0;
      pulses++;
      Config c = getConfig();
      double reach = radius * radius;
      if (owner.location().sameWorld(center) && owner.location().distanceSquared(center) <= reach) {
        owner.addEffect(EffectInstance.of(FIRE_RESISTANCE, c.buffTicks, 0));
        owner.addEffect(EffectInstance.of(SPEED, c.buffTicks, 0));
      }
      for (LivingRef target : AxesKit.around(owner, center, radius)) {
        if (target instanceof PlayerRef rival) {
          if (second && TargetRules.harmable(SoulfireThrow.this, owner, rival) && !rival.fireImmune()
              && !rival.hasEffect(FIRE_RESISTANCE)) {
            AbilityDamage.dealAs(rival, byLevel(c.playerDpsByLevel, level), IN_FIRE, owner);
          }
          continue;
        }
        if (!TargetRules.claimed(target)) {
          NetherBurn.sear(SoulfireThrow.this, target, byLevel(c.dpsByLevel, level), c.searTicks, owner);
        }
      }
      if (pulses > 1) {
        cue(center, new FxCue(AxesDeclarations.CUE_SOULFIRE_THROW, FxArgs.builder().flag("pulse", true).build()),
            FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> ring(fx, radius));
      }
    }
  }

  @ConfigDescription("A Worldsplitter throw that lands leaves a circle of soul fire that burns everything inside, even fire-proof creatures.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the soul fire circle at levels 1, 2 and 3, in blocks.", impact = "Higher values burn a wider area.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Seconds the circle burns at levels 1, 2 and 3. Keep it below the cooldown so circles never overlap.", impact = "Higher values hold the zone longer.")
    int[] secondsByLevel = {5, 6, 7};
    @ConfigDoc(value = "Soul-fire damage per second to creatures inside at levels 1, 2 and 3; fire immunity and Fire Resistance do not stop it.", impact = "Higher values burn creatures faster.")
    double[] dpsByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Fire damage per second to other players inside at levels 1, 2 and 3; armor reduces it and Fire Resistance stops it.", impact = "Higher values make the circle more dangerous in PvP.")
    double[] playerDpsByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Ticks a creature keeps burning after its last pulse inside the circle.", impact = "Higher values let the burn follow creatures out of the circle.")
    int searTicks = 20;
    @ConfigDoc(value = "Ticks of Fire Resistance and Speed I each pulse gives the thrower standing inside.", impact = "Higher values keep the buffs a little after stepping out.")
    int buffTicks = 30;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
