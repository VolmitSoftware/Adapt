package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class KineticsBreachwright extends SimpleAdaptation<KineticsBreachwright.Config> {
  public static final Id ID = Id.adapt("kinetics/breachwright");
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");
  private static final String CONTACT = "contact";
  private static final int FLAKE_TICKS = 10;
  private final Cooldowns targetCooldowns = cooldowns();
  private final KineticsShred shred = new KineticsShred(this);
  private final Map<UUID, Shredded> shredded = new ConcurrentHashMap<>();

  public KineticsBreachwright() {
    super(ID);
    needs(PlatformNeed.item("mace"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_scrap"));
    setInterval(9999);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getArmorShred(level), 1), 1);
    statLore(v, Format.f(getToughnessShred(level), 1), 2);
    statLore(v, Format.duration(getShredTicks(level) * 50D, 1), 3);
  }

  @Override
  public void onTick() {
    targetCooldowns.clearExpired(getConfig().targetCooldownMs);
    if (!shredded.isEmpty()) {
      long now = System.currentTimeMillis();
      shredded.values().removeIf((Shredded mark) -> now >= mark.untilMs());
    }
  }

  @Override
  public void unregister() {
    shredded.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!resultAllowsShred(e.originalResult(), e.result())) {
      return;
    }

    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    applyAt(p, e.target());
  }

  /**
   * Breachwright's armor shred on {@code target} at the player's level, as if the player's own smash landed; false
   * without Breachwright, where the player may not harm it, or inside its per-target recharge.
   */
  public boolean applyAt(PlayerRef p, LivingRef target) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return false;
    }

    if (target == null || !target.isValid() || target.isDead()) {
      return false;
    }

    boolean allowed = target instanceof PlayerRef ? canPVP(p, target.location()) : canPVE(p, target.location());
    if (!allowed) {
      return false;
    }

    if (!targetCooldowns.isReady(target.uuid(), getConfig().targetCooldownMs)) {
      return false;
    }

    targetCooldowns.mark(target.uuid());
    KineticsShred.Cut cut = new KineticsShred.Cut(getArmorShred(level), getToughnessShred(level), getShredTicks(level));
    AdaptApi.scheduler().runEntity(target, () -> shred.apply(target, cut));
    shredFx(p, target, cut.ticks());
    addStat(p, "kinetics.smash.shreds", 1);
    if (masterworked(p)) {
      shredded.put(target.uuid(), new Shredded(p.uuid(), cut, System.currentTimeMillis() + (cut.ticks() * 50L)));
    }
    return true;
  }

  /** Masterwork: a spear hit on a target your smash still shreds starts its shred timer over. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (shredded.isEmpty()) {
      return;
    }
    Shredded mark = shredded.get(e.entity().uuid());
    long now = System.currentTimeMillis();
    if (mark == null || now >= mark.untilMs() || !(e.damager() instanceof PlayerRef attacker)
        || !attacker.uuid().equals(mark.shredder())) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || !masterworked(combat.attacker())) {
      return;
    }
    LivingRef target = combat.target();
    shredded.put(target.uuid(), new Shredded(mark.shredder(), mark.cut(), now + (mark.cut().ticks() * 50L)));
    AdaptApi.scheduler().runEntity(target, () -> shred.apply(target, mark.cut()));
  }

  private record Shredded(UUID shredder, KineticsShred.Cut cut, long untilMs) {
  }

  /**
   * Iron plate chips knocked off the side the mace came from. The worn plate stays on as the shred layer for modded
   * viewers; other viewers see iron chips fall from the chest every half second until the shred ends.
   */
  private void shredFx(PlayerRef p, LivingRef target, int ticks) {
    Loc contact = FxAnchors.contact(target, p.location());
    Vec3 toward = p.location().position().subtract(target.location().position());
    Vec3 direction = new Vec3(toward.x(), 0D, toward.z());
    double chest = target.height() * FxAnchors.CONTACT_HEIGHT;
    BlockStateRef iron = AdaptApi.platform().host().items().blockState(IRON_BLOCK);
    Fx.cue(this, target, new FxCue(KineticsMotionIds.CUE_SHRED, FxArgs.builder().vector(CONTACT, contact.position())
            .vector("direction", direction).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          if (iron != null) {
            fx.particle(Particles.blockCrack(iron), 6, 0D, chest, 0D, 0.2D, 0D);
            FxTimeline.follow(this, target, FxKind.AESTHETIC, p).duration(ticks).priority(FxPriority.AMBIENT)
                .frame((FxEmitter flake, int tick, double progress) -> {
                  if (tick % FLAKE_TICKS == FLAKE_TICKS / 2) {
                    flake.particle(Particles.blockCrack(iron), 2, 0D, chest, 0D, 0.15D, 0D);
                  }
                }).start();
          }
          fx.sound(Sounds.BLOCK_ANVIL_LAND, 0.35F, 1.4F);
        });
  }

  static boolean resultAllowsShred(boolean originalResult, UseResult result) {
    return result == UseResult.ALLOW || (result == UseResult.DEFAULT && originalResult);
  }

  public static int shredDurationTicks(double base, double factor, double levelPercent) {
    double ticks = base + (levelPercent * factor);
    if (Double.isNaN(ticks)) {
      return 1;
    }
    return Math.max(1, (int) Math.round(ticks));
  }

  private double getArmorShred(int level) {
    return getConfig().armorShredBase + (getLevelPercent(level) * getConfig().armorShredFactor);
  }

  private double getToughnessShred(int level) {
    return getConfig().toughnessShredBase + (getLevelPercent(level) * getConfig().toughnessShredFactor);
  }

  private int getShredTicks(int level) {
    return shredDurationTicks(getConfig().shredTicksBase, getConfig().shredTicksFactor, getLevelPercent(level));
  }

  @ConfigDescription("Your mace smashes shred the target's armor for a short time.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base armor points removed from smashed targets at level 1.", impact = "Higher values make smashed targets take noticeably more damage.")
    double armorShredBase = 2;
    @ConfigDoc(value = "Additional armor points removed at max level.", impact = "Higher values make max-level smashes strip more armor.")
    double armorShredFactor = 4;
    @ConfigDoc(value = "Base armor toughness removed from smashed targets at level 1.", impact = "Higher values weaken heavily armored targets more.")
    double toughnessShredBase = 1;
    @ConfigDoc(value = "Additional armor toughness removed at max level.", impact = "Higher values weaken heavily armored targets more as levels increase.")
    double toughnessShredFactor = 3;
    @ConfigDoc(value = "Base shred duration in ticks at level 1.", impact = "Higher values keep targets shredded longer.")
    double shredTicksBase = 80;
    @ConfigDoc(value = "Additional shred duration in ticks granted at max level.", impact = "Higher values keep targets shredded longer as levels increase.")
    double shredTicksFactor = 60;
    @ConfigDoc(value = "Per-target cooldown in milliseconds between shreds.", impact = "Higher values prevent re-shredding the same target as often.")
    long targetCooldownMs = 3000;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
