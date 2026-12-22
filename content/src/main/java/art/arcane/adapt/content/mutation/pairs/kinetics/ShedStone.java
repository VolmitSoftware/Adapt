package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Pickaxe, second ability: hold Heavy Frame's stance for half a second with Stone Skin on you and
 * release it. Every tier is spent in a shockwave that hurts and throws foes around you, and each tier leaves absorption.
 */
public final class ShedStone extends PairAbility<ShedStone.Config> {
  static final Id CUE = Id.adapt("kinetics/shed_stone");
  private static final String SLOT = "shed-stone";
  private final Map<UUID, Long> stances = playerState();
  private final Map<UUID, Shell> shells = new ConcurrentHashMap<>();

  public ShedStone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("polished_andesite"));
    requires(PickaxeStoneSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().perTierByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().absorbCapByLevel, level) / 2D, 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    for (UUID id : shells.keySet()) {
      PlayerRef p = AdaptApi.platform().host().player(id);
      if (p != null) {
        strip(p);
      }
    }
    shells.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (getActiveLevel(p) <= 0) {
      return;
    }
    if (e.isSneaking()) {
      long start = AdaptApi.clock().tick();
      AdaptApi.scheduler().runEntity(p, () -> {
        if (p.isSneaking() && KineticsKit.braced(p)) {
          stances.put(p.uuid(), start);
        }
      }, 1L);
      return;
    }
    Long start = stances.remove(p.uuid());
    if (start != null && AdaptApi.clock().tick() - start >= getConfig().holdTicks && KineticsKit.holdsMaceOrSpear(p)
        && PickaxeStoneSkin.tier(p) > 0) {
      fire(p, null, p.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stances.remove(e.player().uuid());
    strip(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    shells.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    int tiers = PickaxeStoneSkin.tier(p);
    if (tiers <= 0) {
      return Outcome.MISSED;
    }
    int level = use.level();
    PickaxeStoneSkin.spend(p);
    Loc origin = p.location();
    double radius = byLevel(c.radiusByLevel, level);
    double damage = byLevel(c.perTierByLevel, level) * tiers;
    for (LivingRef foe : KineticsKit.foes(this, p, origin, radius, KineticsKit.MAX_CREATURES)) {
      double hit = foe instanceof PlayerRef ? Math.min(damage * c.playerScale, c.playerCap) : damage;
      AbilityDamage.deal(foe, hit, p);
      if (foe instanceof PlayerRef || TargetRules.movable(p, foe)) {
        throwBack(foe, origin);
      }
    }
    absorb(p, tiers, level);
    BlockRef ground = KineticsKit.ground(p);
    cue(origin, new FxCue(CUE, KineticsKit.args(this).number("radius", radius).integer("tiers", tiers)
            .id("block", ground.type()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(ground.state()), 16, 0D, 0.3D, 0D, radius * 0.5D, 0.2D)
            .sound(Sounds.BLOCK_STONE_BREAK, 1F, 0.7F));
    HudStatus.cooldown(p, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  private void throwBack(LivingRef foe, Loc origin) {
    Config c = getConfig();
    Vec3 away = foe.location().position().subtract(origin.position()).withY(0D);
    Vec3 direction = away.lengthSquared() < 1.0E-6D ? Vec3.fromRotation(origin.yaw(), 0F) : away.normalize();
    AdaptApi.scheduler().runEntity(foe, () -> {
      if (foe.isValid() && !foe.isDead()) {
        foe.setVelocity(direction.multiply(c.pushBlocks * c.speedPerBlock).add(0D, c.lift, 0D));
      }
    });
  }

  /** Tops absorption up to what the spent tiers give, never past the cap and never on top of an earlier cast. */
  private void absorb(PlayerRef p, int tiers, int level) {
    Config c = getConfig();
    double cap = Math.min(byLevel(c.absorbCapByLevel, level), tiers * c.absorbPerTier);
    double current = Math.max(0D, p.absorption());
    double gain = cap - current;
    if (gain <= 0D) {
      return;
    }
    double ours = held(p) + gain;
    shells.put(p.uuid(), new Shell(ours, AdaptApi.clock().millis() + c.absorbTicks * 50L));
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (p.hasAttribute(Attributes.MAX_ABSORPTION) || attributes.isEmulated(Attributes.MAX_ABSORPTION)) {
      attributes.applyTimed(p, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, ours, AttributeOperation.ADD_VALUE,
          c.absorbTicks);
    }
    p.setAbsorption(current + gain);
    Shell shell = shells.get(p.uuid());
    AdaptApi.scheduler().runEntity(p, () -> {
      if (shells.get(p.uuid()) == shell) {
        strip(p);
      }
    }, c.absorbTicks);
  }

  /** The absorption this ability still holds on the player: what it added, less what hits have eaten since. */
  double held(PlayerRef p) {
    Shell shell = shells.get(p.uuid());
    if (shell == null || shell.until() < AdaptApi.clock().millis()) {
      return 0D;
    }
    return Math.min(shell.points(), Math.max(0D, p.absorption()));
  }

  private void strip(PlayerRef p) {
    Shell shell = shells.remove(p.uuid());
    if (shell == null) {
      return;
    }
    double absorption = Math.max(0D, p.absorption());
    p.setAbsorption(absorption - Math.min(shell.points(), absorption));
    AdaptAttributeService.get().remove(p, getId().toString(), SLOT, Attributes.MAX_ABSORPTION);
  }

  private record Shell(double points, long until) {
  }

  @ConfigDescription("Release Heavy Frame's stance with Stone Skin on you to burst it off as a shockwave that hurts and throws nearby foes, and keep part of it as absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shockwave radius at levels 1, 2 and 3, in blocks.", impact = "Higher values catch foes farther away.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Damage per Stone Skin tier spent at levels 1, 2 and 3.", impact = "Higher values hit harder for every tier.")
    double[] perTierByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Absorption each spent tier gives, in half hearts.", impact = "Higher values leave more golden hearts.")
    double absorbPerTier = 2D;
    @ConfigDoc(value = "Most absorption the burst leaves at levels 1, 2 and 3, in half hearts.", impact = "Higher values raise the ceiling.")
    double[] absorbCapByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "How long the absorption lasts, in ticks.", impact = "Higher values keep the hearts longer.")
    long absorbTicks = 160L;
    @ConfigDoc(value = "Share of the damage a player takes.", impact = "Higher values make it hit players harder.")
    double playerScale = 0.5D;
    @ConfigDoc(value = "Most damage a player takes from one burst.", impact = "Higher values lift the player cap.")
    double playerCap = 8D;
    @ConfigDoc(value = "Ticks the stance must be held before release.", impact = "Higher values slow the burst down.")
    int holdTicks = 10;
    @ConfigDoc(value = "How far foes are thrown, in blocks.", impact = "Higher values throw foes farther.")
    double pushBlocks = 3D;
    @ConfigDoc(value = "Horizontal speed per block of throw.", impact = "Higher values make each block of throw faster.")
    double speedPerBlock = 0.18D;
    @ConfigDoc(value = "Upward speed of the throw.", impact = "Higher values lift foes higher.")
    double lift = 0.25D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
