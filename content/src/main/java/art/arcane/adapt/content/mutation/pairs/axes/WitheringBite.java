package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeShards;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Nether, first ability: every axe hit, swing or Sundering Cleave arc, withers what it strikes. The wither
 * is refreshed, never stacked, and a target at the hitter's full Sunder shred cannot regain health while it lasts.
 */
public final class WitheringBite extends PairAbility<WitheringBite.Config> {
  static final Id WITHER = Id.minecraft("wither");
  private static final Vec3 FLAKE = new Vec3(0.06D, 0.02D, 0.06D);

  /** Per withered creature, who withered it and the tick the wither from this ability runs out. */
  private final Map<UUID, Bite> bites = new ConcurrentHashMap<>();

  public WitheringBite(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coal"));
    AxesKit.onCleave(this, this::cleaved);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().secondsByLevel, level) * 1000L, 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing() || getActiveLevel(player) <= 0
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      return;
    }
    fire(player, target, target.location(), false, new Hit(target, true));
  }

  private void cleaved(PlayerRef player, SunderingCleave.Cleave cleave) {
    if (cleave.hit().isCancelled() || getActiveLevel(player) <= 0) {
      return;
    }
    for (LivingRef struck : cleave.arcTargets()) {
      fire(player, struck, struck.location(), false, new Hit(struck, false));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = hit.target();
    if (target.isDead() || !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().secondsByLevel, use.level()) * 20;
    wither(target, byLevel(getConfig().amplifierByLevel, use.level()), ticks);
    long until = AdaptApi.clock().tick() + ticks;
    bites.merge(target.uuid(), new Bite(player.uuid(), until),
        (Bite held, Bite next) -> new Bite(next.owner(), Math.max(held.untilTick(), next.untilTick())));
    addStat(player, "axes.withering-bite.withered", 1);
    show(player, target, hit.primary());
    return Outcome.QUIET;
  }

  /** Lays Wither {@code amplifier} for {@code ticks}, only raising what the target already carries. */
  static void wither(LivingRef target, int amplifier, int ticks) {
    EffectInstance held = target.effect(WITHER);
    if (held != null && (held.amplifier() > amplifier
        || held.amplifier() == amplifier && held.durationTicks() >= ticks)) {
      return;
    }
    target.addEffect(EffectInstance.of(WITHER, ticks, amplifier));
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityRegainHealthEvent e) {
    if (!(e.entity() instanceof LivingRef target)) {
      return;
    }
    Bite bite = bites.get(target.uuid());
    if (bite == null) {
      return;
    }
    if (AdaptApi.clock().tick() >= bite.untilTick() || !target.hasEffect(WITHER)) {
      bites.remove(target.uuid(), bite);
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(bite.owner());
    if (owner != null && SlagBurst.fullShred(owner, target)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    bites.remove(e.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    bites.remove(e.entity().uuid());
  }

  @Override
  public void unregister() {
    bites.clear();
    super.unregister();
  }

  /** Ash flakes off the edge for the struck creature, then dark smoke rising off it; the hurt sound on the swing only. */
  private void show(PlayerRef player, LivingRef target, boolean swing) {
    Loc at = FxAnchors.contact(target, player.location());
    Vec3 away = at.position().subtract(player.location().position());
    FxArgs args = FxArgs.builder().number("height", target.height()).flag("swing", swing).build();
    AxeShards.pack(this, player, at, away, PackLook.FRAGMENT, SkillMaterial.NETHER_CRUST, 2, FLAKE, 0.4D, 0.5D, 4, 6);
    cue(target, new FxCue(AxesDeclarations.CUE_WITHERING_BITE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.NETHER_CRUST, 0.6F), 4, 0D, target.height() * 0.5D, 0D, 0.2D, 0D);
          fx.particle(Particles.SMOKE, 3, 0D, target.height() * 0.7D, 0D, 0.15D, 0.01D);
          fx.particle(Particles.WHITE_ASH, 4, 0D, target.height() * 0.6D, 0D, 0.25D, 0D);
          if (swing) {
            fx.sound(Sounds.ENTITY_WITHER_SKELETON_HURT, 0.35F, 0.8F);
          }
        });
  }

  /** A creature an axe struck; {@code primary} for the swing's own target, false for an arc target. */
  private record Hit(LivingRef target, boolean primary) {
  }

  private record Bite(UUID owner, long untilTick) {
  }

  @ConfigDescription("Every axe hit and Sundering Cleave arc hit withers what it strikes; fully shredded targets cannot heal while it lasts.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wither amplifier at levels 1, 2 and 3; 0 is Wither I.", impact = "Higher values drain health faster.")
    int[] amplifierByLevel = {0, 0, 1};
    @ConfigDoc(value = "Seconds the wither lasts at levels 1, 2 and 3; each hit refreshes it, never stacks it.", impact = "Higher values keep targets rotting and unable to heal longer.")
    int[] secondsByLevel = {3, 4, 5};
  }
}
