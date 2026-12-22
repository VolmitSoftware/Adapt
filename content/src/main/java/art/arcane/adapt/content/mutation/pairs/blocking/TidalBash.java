package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Seaborne, third ability: every landed bash breaks like a wave. Creatures in front are swept back and
 * soaked: the basher's melee and trident hits on a soaked creature call Storm Strike as if the basher were wet, and
 * Impaling counts the creature as wet. The wave puts out fire on the basher.
 */
public final class TidalBash extends ShieldAbility<TidalBash.Config> {
  private static final Id IMPALING = Id.minecraft("impaling");
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final Id SPLASH_SOUND = Id.minecraft("entity.player.splash.high_speed");

  /** Soaked creature to who soaked it and when it dries, epoch millis. */
  private final Map<UUID, Soak> soaked = new ConcurrentHashMap<>();

  public TidalBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_crystals"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void unregister() {
    soaked.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pushByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().soakTicks * 50D, 0), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    fire(striker, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    int level = use.level();
    Vec3 dir = GuardFx.level(p);
    long now = System.currentTimeMillis();
    soaked.values().removeIf((Soak soak) -> soak.until() <= now);
    List<LivingRef> wave = new ArrayList<>();
    LivingRef primary = use.target();
    if (primary != null && strikable(p, primary)) {
      wave.add(primary);
    }
    double reach = c.coneBlocks;
    Vec3 from = p.location().position();
    for (EntityRef entity : p.world().entitiesIn(Box.around(from.add(0D, 1D, 0D), reach, c.coneHeight, reach),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(p.uuid()))) {
      LivingRef target = (LivingRef) entity;
      Vec3 offset = target.location().position().subtract(from).withY(0D);
      double distance = offset.length();
      if (wave.size() >= c.maxTargets || (primary != null && target.uuid().equals(primary.uuid())) || distance > reach
          || (distance > 0.5D && offset.normalize().dot(dir) < Math.cos(Math.toRadians(c.coneHalfDegrees)))
          || !strikable(p, target)) {
        continue;
      }
      wave.add(target);
    }
    int accents = 0;
    for (LivingRef target : wave) {
      boolean player = target instanceof PlayerRef;
      double push = byLevel(c.pushByLevel, level) * (player ? c.playerShare : 1D);
      long ticks = player ? c.playerSoakTicks : c.soakTicks;
      long until = now + ticks * 50L;
      BlockingBulwarkBash.shove(this, p, target, push, 0);
      SeaborneWet.soak(target.uuid(), until);
      SeaborneStormStrike.soakedBy(target.uuid(), p.uuid(), until);
      soaked.put(target.uuid(), new Soak(p.uuid(), until));
      if (accents++ < Signature.ACCENT_CAP) {
        GuardFx.cue(this, target, BlockingDeclarations.CUE_TIDAL_BASH, FxArgs.builder().flag("soak", true)
                .vector("direction", dir).integer("ticks", (int) ticks).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
            (FxEmitter fallback) -> fallback.particle(Particles.SPLASH, 8, 0D, 0.3D, 1D, 0.3D, 0.05D));
      }
    }
    if (p.fireTicks() > 0) {
      p.setFireTicks(0);
    }
    GuardFx.cue(this, p.location(), BlockingDeclarations.CUE_TIDAL_BASH, FxArgs.builder().vector("direction", dir)
            .number("length", reach).number("spread", Math.tan(Math.toRadians(c.coneHalfDegrees))).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .line(Particles.SPLASH, dir.x() * reach, 0.5D, dir.z() * reach, 12)
            .sound(SPLASH_SOUND, 0.9F, 1.0F));
    return Outcome.QUIET;
  }

  private boolean strikable(PlayerRef p, LivingRef target) {
    return !target.isDead() && target.isValid() && TargetRules.harmable(this, p, target) && !isProtectedFriendly(p, target)
        && (target instanceof PlayerRef || !TargetRules.claimed(target));
  }

  /** A trident hit on a creature this player soaked adds Impaling where vanilla would not, as if the creature were wet. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void impaling(EntityDamageByEntityEvent e) {
    if (soaked.isEmpty() || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Soak soak = soaked.get(target.uuid());
    PlayerRef attacker = tridentWielder(e);
    if (soak == null || attacker == null || !soak.player().equals(attacker.uuid()) || System.currentTimeMillis() >= soak.until()
        || getActiveLevel(attacker) <= 0) {
      return;
    }
    ItemRef weapon = e.damager() instanceof ProjectileRef thrown ? thrown.item() : attacker.inventory().mainHand();
    int level = weapon == null ? 0 : weapon.enchantmentLevel(IMPALING);
    if (level > 0 && !target.has(EntityTrait.WATER_MOB) && !target.has(EntityTrait.FISH)) {
      e.setDamage(e.damage() + getConfig().impalingPerLevel * level);
    }
  }

  private static @Nullable PlayerRef tridentWielder(EntityDamageByEntityEvent e) {
    if (e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef melee
        && TRIDENT.equals(melee.inventory().mainHand().type())) {
      return melee;
    }
    if (e.damager() instanceof ProjectileRef thrown && TRIDENT.equals(thrown.type()) && thrown.shooter() instanceof PlayerRef thrower) {
      return thrower;
    }
    return null;
  }

  private record Soak(UUID player, long until) {
  }

  @ConfigDescription("A landed bash sends a wave that sweeps creatures back and soaks them; soaked creatures draw Storm Strike on your hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the wave shoves each creature at levels 1, 2 and 3.", impact = "Higher values sweep creatures farther.")
    double[] pushByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks a creature stays soaked.", impact = "Higher values keep Storm Strike open longer.")
    int soakTicks = 120;
    @ConfigDoc(value = "Ticks a player stays soaked.", impact = "Higher values keep Storm Strike open longer on players.")
    int playerSoakTicks = 60;
    @ConfigDoc(value = "Share of the shove a player takes.", impact = "Higher values shove players farther.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Length of the wave cone, in blocks.", impact = "Higher values reach farther out.")
    double coneBlocks = 6D;
    @ConfigDoc(value = "Half angle of the wave cone, in degrees.", impact = "Higher values sweep a wider fan.")
    double coneHalfDegrees = 45D;
    @ConfigDoc(value = "Height the wave reaches above and below the bash, in blocks.", impact = "Higher values catch creatures on other levels.")
    double coneHeight = 2D;
    @ConfigDoc(value = "Most creatures one wave sweeps.", impact = "Higher values sweep bigger crowds.")
    int maxTargets = 16;
    @ConfigDoc(value = "Extra damage per Impaling level on a soaked creature that vanilla Impaling would skip.", impact = "Higher values reward Impaling more.")
    double impalingPerLevel = 2.5D;
  }
}
