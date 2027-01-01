package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthArmorLayer;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Stealth leading Blocking, third ability: each Mirror Guard negate refills Umbral Form's armor layer and marks it
 * Mirrored. When a hit breaks a Mirrored layer, that hit is negated and answered as a Mirror Guard, without spending its
 * cooldown and without marking the layer again.
 */
public final class ShadowGuard extends PairAbility<ShadowGuard.Config> {
  static final Id CUE = StealthDeclarations.cue("shadow_guard");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Rgb RIM_TINT = new Rgb(200, 210, 224);
  private static final double CONTACT_OUT = 0.45D;
  private static final double CONTACT_HEIGHT = 1.1D;
  private static final double BODY_HEIGHT = 1.0D;

  private final Map<UUID, Long> mirrored = playerState();
  private final Map<UUID, Long> lastGuard = playerState();
  private final ThreadLocal<UUID> reflecting = new ThreadLocal<>();
  private Subscription negates = Subscription.NONE;
  private Subscription caps = Subscription.NONE;

  public ShadowGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    requires(MirrorGuard.ID, UmbralForm.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reflectByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().autoGuardMinMillis, 0), 2);
    statLore(v, onOff(level >= getConfig().slowFromLevel), 3);
    statLore(v, onOff(level >= getConfig().veilFromLevel), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    negates = MirrorGuard.onNegate(this::banked);
    caps = MirrorGuard.onReflect((PlayerRef guard, LivingRef attacker, double damage) ->
        attacker instanceof PlayerRef && guard.uuid().equals(reflecting.get())
            ? Math.min(damage, getConfig().playerReflectCap) : damage);
  }

  /** A real Mirror Guard negate fills the layer and marks it. */
  private void banked(PlayerRef player) {
    UmbralForm umbral = StealthKit.enabled(UmbralForm.ID, UmbralForm.class);
    if (umbral == null || getActiveLevel(player) <= 0 || !usable() || !requirementsMet(player)) {
      return;
    }
    umbral.addArmor(player, umbral.maxArmor(player));
    mirrored.put(player.uuid(), AdaptApi.clock().millis());
    Loc body = player.location().add(0D, BODY_HEIGHT, 0D);
    show(player, body, FxArgs.builder().flag("charge", true).build(), false);
    addStat(player, "stealth.shadow-guard.layers-charged", 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof PlayerRef player)
        || !mirrored.containsKey(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    UmbralForm umbral = StealthKit.enabled(UmbralForm.ID, UmbralForm.class);
    if (umbral == null || !StealthArmorLayer.isConsumableCharge(umbral.armor(player))) {
      mirrored.remove(player.uuid());
      return;
    }
    Long last = lastGuard.get(player.uuid());
    if (StealthArmorLayer.bypassesArmor(e)
        || (last != null && AdaptApi.clock().millis() - last < getConfig().autoGuardMinMillis)) {
      return;
    }
    fire(player, BlockingParry.attacker(e.damager()), player.location(), false, e);
  }

  /** A layer that is gone, broken by any hit, is no longer Mirrored. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !mirrored.containsKey(player.uuid())) {
      return;
    }
    UmbralForm umbral = StealthKit.enabled(UmbralForm.ID, UmbralForm.class);
    if (umbral == null || !StealthArmorLayer.isConsumableCharge(umbral.armor(player))) {
      mirrored.remove(player.uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    MirrorGuard guard = StealthKit.enabled(MirrorGuard.ID, MirrorGuard.class);
    UmbralForm umbral = StealthKit.enabled(UmbralForm.ID, UmbralForm.class);
    if (hit == null || guard == null || umbral == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    PlayerRef player = use.player();
    int level = use.level();
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    mirrored.remove(player.uuid());
    lastGuard.put(player.uuid(), AdaptApi.clock().millis());
    umbral.on((EntityDamageEvent) hit);
    reflecting.set(player.uuid());
    try {
      guard.reflect(player, hit, byLevel(c.reflectByLevel, level));
    } finally {
      reflecting.remove();
    }
    if (attacker != null && level >= c.slowFromLevel) {
      AdaptApi.scheduler().runEntity(attacker, () -> attacker.addEffect(EffectInstance.of(SLOWNESS, c.slowTicks, c.slowAmplifier)));
    }
    if (level >= c.veilFromLevel) {
      AdaptApi.scheduler().runEntity(player, () -> umbral.vanish(player, c.veilTicks), 1L);
      if (attacker instanceof MobRef mob) {
        LoseTarget.drop(mob);
      }
    }
    HudStatus.cooldown(player, this, c.autoGuardMinMillis);
    showGuard(player, hit.damager(), attacker);
    addStat(player, "stealth.shadow-guard.hits-mirrored", 1);
    return Outcome.QUIET;
  }

  private void showGuard(PlayerRef player, EntityRef damager, LivingRef attacker) {
    Vec3 toward = damager.location().position().subtract(player.location().position());
    Vec3 flat = new Vec3(toward.x(), 0D, toward.z());
    Vec3 out = flat.lengthSquared() < 1.0E-6D ? player.location().direction() : flat.normalize();
    Loc contact = player.location().add(out.x() * CONTACT_OUT, CONTACT_HEIGHT, out.z() * CONTACT_OUT);
    show(player, contact, FxArgs.builder().vector("dir", out.multiply(-1D)).flag("melee", attacker != null
        && damager.uuid().equals(attacker.uuid())).build(), true);
  }

  private void show(PlayerRef player, Loc at, FxArgs args, boolean breaks) {
    cue(at, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      if (breaks) {
        fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1.25F);
        fx.particle(Particles.SMOKE, 1, 0D, 0D, 0D, 0.05D, 0.01D);
      } else {
        fx.sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.3F, 1.5F);
      }
    });
    StealthFx.pack(this, at, player, PackLook.WARD, RIM_TINT, breaks ? 0.55D : 0.8D, breaks ? 4 : 8, null);
  }

  @Override
  public void unregister() {
    negates.cancel();
    caps.cancel();
    super.unregister();
  }

  @ConfigDescription("Each Mirror Guard negate charges your ghost armor. A hit that breaks charged ghost armor is mirrored back like a guard.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a melee hit dealt back to its attacker at levels 1, 2 and 3.", impact = "Higher values return more of the blow.")
    double[] reflectByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Least time between two automatic guards, in milliseconds.", impact = "Lower values let the ghost armor guard more often.")
    long autoGuardMinMillis = 4_000L;
    @ConfigDoc(value = "Most damage one automatic guard deals back to a player.", impact = "Higher values make the guard deadlier against players.")
    double playerReflectCap = 8D;
    @ConfigDoc(value = "First level at which the attacker is slowed.", impact = "Lower values give the slow to more levels.")
    int slowFromLevel = 2;
    @ConfigDoc(value = "Ticks the attacker is slowed.", impact = "Higher values slow the attacker longer.")
    int slowTicks = 20;
    @ConfigDoc(value = "Amplifier of that Slowness; 1 is Slowness II.", impact = "Higher values slow harder.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "First level at which you drop back into the veil and the attacker loses you.", impact = "Lower values give the veil to more levels.")
    int veilFromLevel = 3;
    @ConfigDoc(value = "Ticks of veil after the guard.", impact = "Higher values keep you hidden longer.")
    int veilTicks = 30;
  }
}
