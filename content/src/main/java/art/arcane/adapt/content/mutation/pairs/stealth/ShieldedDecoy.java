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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.stealth.DecoyActor;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Blocking, first ability: your Shadow Decoy raises your shield. Arrows that hit it fly back at their
 * shooters, a few per decoy, and melee hits it takes build counter stacks that your next melee hit spends as extra
 * damage, as Counter Guard discharges.
 */
public final class ShieldedDecoy extends PairAbility<ShieldedDecoy.Config> {
  private Subscription decoyKey = Subscription.NONE;
  private static final String PIP_KEY = "shielded_decoy";
  private static final Rgb PIP_COLOR = Rgb.of(0xB8C4D0);
  private static final double MIN_RETURN_SPEED = 1.6D;
  private final Map<UUID, Integer> reflected = new ConcurrentHashMap<>();
  private final Map<UUID, Guard> guards = new ConcurrentHashMap<>();

  public ShieldedDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().reflectsByLevel, level), 1);
    statLore(v, byLevel(getConfig().hitsPerStackByLevel, level), 2);
    statLore(v, byLevel(getConfig().maxStacksByLevel, level), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    decoyKey = DecoyWatch.onKey(this, this::equip);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    equip(e.player());
  }

  private void equip(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      EntityRef decoy = StealthKit.decoy(player);
      if (decoy != null) {
        AdaptApi.scheduler().runEntity(decoy, () -> {
          DecoyActor actor = StealthKit.actor(decoy);
          if (actor != null) {
            actor.equipShield();
          }
        });
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent hit)) {
      return;
    }
    if (hit.damager() instanceof PlayerRef attacker) {
      discharge(attacker, hit);
      return;
    }
    PlayerRef owner = StealthKit.online(StealthKit.decoyOwner(e.entity()));
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, null, e.entity().location(), false, hit);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    guards.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef owner = use.player();
    if (hit == null) {
      return Outcome.MISSED;
    }
    if (hit.damager() instanceof ProjectileRef arrow) {
      return reflect(owner, hit, arrow, use.level());
    }
    if (!(hit.damager() instanceof MobRef)) {
      return Outcome.MISSED;
    }
    DecoyActor actor = StealthKit.actor(hit.entity());
    if (actor == null || !actor.block(hit.damager().location().add(0D, 1.5D, 0D))) {
      return Outcome.MISSED;
    }
    Guard guard = guards.computeIfAbsent(owner.uuid(), (UUID id) -> new Guard());
    int max = byLevel(getConfig().maxStacksByLevel, use.level());
    int stacks;
    synchronized (guard) {
      guard.hits++;
      if (guard.hits < byLevel(getConfig().hitsPerStackByLevel, use.level())) {
        return Outcome.MISSED;
      }
      guard.hits = 0;
      guard.stacks = Math.min(max, guard.stacks + 1);
      guard.until = System.currentTimeMillis() + getConfig().stackMillis;
      stacks = guard.stacks;
    }
    pips(owner, stacks, max, (int) Math.max(1L, getConfig().stackMillis / 50L));
    return Outcome.INSTANT;
  }

  private Outcome reflect(PlayerRef owner, EntityDamageByEntityEvent hit, ProjectileRef arrow, int level) {
    EntityRef decoy = hit.entity();
    if (!(arrow.shooter() instanceof LivingRef shooter) || shooter instanceof PlayerRef || shooter.isDead()) {
      return Outcome.MISSED;
    }
    int used = reflected.getOrDefault(decoy.uuid(), 0);
    if (used >= byLevel(getConfig().reflectsByLevel, level) || !canDamageTarget(owner, shooter)) {
      return Outcome.MISSED;
    }
    if (!arrow.type().equals(Id.minecraft("arrow")) && !arrow.type().equals(Id.minecraft("spectral_arrow"))) {
      return Outcome.MISSED;
    }
    Loc guard = decoy.location().add(0, 1.2D, 0);
    Loc eyes = shooter.eyeLocation();
    ProjectileSnapshot snapshot = arrow.snapshot();
    if (snapshot == null || !eyes.sameWorld(guard)) {
      return Outcome.MISSED;
    }
    Vec3 aim = eyes.position().subtract(guard.position());
    if (aim.lengthSquared() < 1.0E-4D) {
      return Outcome.MISSED;
    }
    DecoyActor actor = StealthKit.actor(decoy);
    if (actor == null || !actor.block(eyes)) {
      return Outcome.MISSED;
    }
    // Start outside the decoy's hitbox. Reusing a cancelled arrow lets vanilla's bounce overwrite its velocity.
    double speed = Math.max(MIN_RETURN_SPEED, arrow.velocity().length());
    Vec3 direction = aim.normalize();
    ProjectileRef returned = snapshot.spawn(guard.add(direction.multiply(0.8D)), direction.multiply(speed), owner,
        projectile -> projectile.setCanPickup(false));
    if (returned == null) {
      return Outcome.MISSED;
    }
    hit.setCancelled(true);
    arrow.remove();
    if (reflected.size() > getConfig().maxRememberedDecoys) {
      reflected.clear();
    }
    reflected.put(decoy.uuid(), used + 1);
    cue(guard, FxCue.of(StealthDeclarations.cue("decoy_reflect")), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.65F, 1.2F));
    return Outcome.INSTANT;
  }

  /** Counter stacks as shield pips over the owner's hotbar, gone when they lapse. */
  private static void pips(PlayerRef owner, int stacks, int max, int ticks) {
    ScreenPort.current().hud(owner, HudWidgets.PIPS, FxArgs.builder().integer(HudWidgets.COUNT, stacks)
        .integer(HudWidgets.MAX, max).integer(HudWidgets.TICKS, Math.max(1, ticks)).color(HudWidgets.COLOR, PIP_COLOR)
        .text(HudWidgets.KEY, PIP_KEY).build());
  }

  private void discharge(PlayerRef attacker, EntityDamageByEntityEvent hit) {
    Guard guard = guards.get(attacker.uuid());
    if (guard == null || !(hit.entity() instanceof LivingRef)) {
      return;
    }
    int stacks;
    synchronized (guard) {
      stacks = System.currentTimeMillis() <= guard.until ? guard.stacks : 0;
      guard.stacks = 0;
    }
    guards.remove(attacker.uuid(), guard);
    if (stacks > 0) {
      pips(attacker, 0, Math.max(1, stacks), 1);
      hit.setDamage(hit.damage() + (stacks * getConfig().damagePerStack));
      cue(hit.entity().location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("guard_discharge"), FxArgs.builder()
              .integer("stacks", stacks).vector("direction", attacker.eyeLocation().direction()).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, attacker, (FxEmitter fx) -> fx.sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.5F, 0.9F));
    }
  }

  @Override
  public void unregister() {
    decoyKey.cancel();
    reflected.clear();
    guards.clear();
    super.unregister();
  }

  private static final class Guard {
    private int hits;
    private int stacks;
    private long until;
  }

  @ConfigDescription("Your decoy reflects arrows and turns melee hits into counter stacks for your next hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrows each decoy sends back at levels 1, 2 and 3.", impact = "Higher values reflect more arrows.")
    int[] reflectsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Melee hits on the decoy per counter stack at levels 1, 2 and 3.", impact = "Lower values build stacks faster.")
    int[] hitsPerStackByLevel = {2, 1, 1};
    @ConfigDoc(value = "Most counter stacks held at levels 1, 2 and 3.", impact = "Higher values allow a bigger counter.")
    int[] maxStacksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Extra damage per stack on your next melee hit.", impact = "Higher values make the counter hit harder.")
    double damagePerStack = 1.5D;
    @ConfigDoc(value = "How long stacks wait for your next hit, in milliseconds.", impact = "Higher values give you more time to counter.")
    long stackMillis = 10_000L;
    @ConfigDoc(value = "Decoys remembered for their reflect count before the record is cleared.", impact = "Bounds memory.")
    int maxRememberedDecoys = 1024;
  }
}
