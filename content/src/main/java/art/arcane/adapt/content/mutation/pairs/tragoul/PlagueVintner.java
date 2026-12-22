package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * TragOul leading Brewing, first ability: a mob that dies carrying a harmful brew effect you gave it passes each effect
 * on through your plague to the mobs around it, one level stronger, for as many generations as the level allows.
 */
public final class PlagueVintner extends PairAbility<PlagueVintner.Config> {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id WITCH_DRINK = Id.minecraft("entity.witch.drink");

  public PlagueVintner(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dragon_breath"));
    requires(PlagueNova.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().targetsByLevel, level), 1);
    statLore(v, byLevel(getConfig().generationsByLevel, level), 2);
  }

  /** A tipped arrow or other hit that lands a harmful effect credits the shooter, as splashes and clouds already do. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || e.cause() != EntityPotionEffectEvent.Cause.ATTACK || e.newEffect() == null
        || e.entity() instanceof PlayerRef) {
      return;
    }
    PlayerRef owner = owner(e.source());
    Id type = e.modifiedType();
    if (owner != null && getActiveLevel(owner) > 0 && Brews.harmful(type) && !Brews.instant(type)) {
      EffectOwners.record(e.entity(), type, owner.uuid(), 0);
    }
  }

  /** Runs before the brewing listener at MONITOR forgets who applied each effect on the corpse. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef corpse = e.entity();
    if (corpse instanceof PlayerRef) {
      return;
    }
    Map<UUID, List<EffectInstance>> byOwner = new LinkedHashMap<>();
    for (EffectInstance effect : corpse.effects()) {
      UUID owner = spreadable(effect) ? EffectOwners.owner(corpse, effect.type()) : null;
      if (owner != null) {
        byOwner.computeIfAbsent(owner, (UUID ignored) -> new ArrayList<>()).add(effect);
      }
    }
    for (Map.Entry<UUID, List<EffectInstance>> entry : byOwner.entrySet()) {
      PlayerRef owner = AdaptApi.platform().host().player(entry.getKey());
      if (owner != null && owner.isOnline() && getActiveLevel(owner) > 0) {
        fire(owner, null, corpse.location(), false, new Death(corpse, entry.getValue()));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Death death = context(Death.class);
    if (death == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    int level = use.level();
    List<LivingRef> hosts = hosts(owner, death.corpse(), level);
    if (hosts.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc source = death.corpse().location().add(0D, death.corpse().height() * 0.6D, 0D);
    int spreadTicks = byLevel(getConfig().spreadTicksByLevel, level);
    int generations = byLevel(getConfig().generationsByLevel, level);
    int cap = byLevel(getConfig().amplifierCapByLevel, level);
    boolean sent = false;
    for (EffectInstance effect : death.effects()) {
      int chain = Math.max(0, EffectOwners.chain(death.corpse(), effect.type()));
      if (chain >= generations) {
        continue;
      }
      int brewed = Math.max(0, effect.amplifier() - chain);
      int amplifier = Math.min(effect.amplifier() + 1, brewed + cap);
      int ticks = Math.max(spreadTicks, effect.durationTicks());
      if (effect.type().equals(LEVITATION)) {
        ticks = Math.min(ticks, getConfig().levitationCapTicks);
      }
      for (LivingRef host : hosts) {
        sent |= infect(owner, host, effect.type(), amplifier, ticks, chain + 1, source);
      }
    }
    if (!sent) {
      return Outcome.MISSED;
    }
    Loc corpseAt = death.corpse().location();
    TragoulCues.play(this, corpseAt, TragOulDeclarations.CUE_PLAGUE_VINTNER,
        FxArgs.builder().integer("phase", 0).color("tint", EffectTints.of(death.effects().get(0).type()))
            .build(), FxPriority.COMBAT, owner, (FxEmitter fx) -> fx.sound(WITCH_DRINK, 0.6F, 0.6F));
    return Outcome.QUIET;
  }

  private boolean infect(PlayerRef owner, LivingRef host, Id type, int amplifier, int ticks, int chain, Loc source) {
    EffectInstance held = host.effect(type);
    if (held != null && held.amplifier() >= amplifier && held.durationTicks() >= ticks) {
      return false;
    }
    AdaptApi.scheduler().runEntity(host, () -> {
      if (!host.isValid() || host.isDead() || !canDamageTarget(owner, host)) {
        return;
      }
      host.addEffect(EffectInstance.of(type, ticks, amplifier));
      EffectOwners.record(host, type, owner.uuid(), chain);
      Loc landing = host.location().add(0D, host.height() * 0.6D, 0D);
      Rgb tint = EffectTints.of(type);
      TragoulCues.play(this, landing, TragOulDeclarations.CUE_PLAGUE_VINTNER,
          TragoulCues.toward(landing, source).integer("phase", 1).color("tint", tint).build(), FxPriority.COMBAT, owner,
          (FxEmitter fx) -> fx.burst(Particles.WITCH, 6, 0.3D));
    });
    return true;
  }

  private boolean spreadable(EffectInstance effect) {
    return !effect.isInfinite() && effect.durationTicks() > 0 && !Brews.instant(effect.type())
        && getConfig().effects.contains(effect.type().toString());
  }

  private List<LivingRef> hosts(PlayerRef owner, LivingRef corpse, int level) {
    Loc at = corpse.location();
    double radius = byLevel(getConfig().radiusByLevel, level);
    int most = byLevel(getConfig().targetsByLevel, level);
    List<LivingRef> found = new ArrayList<>();
    Set<UUID> seen = new HashSet<>();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && !(living instanceof PlayerRef) && living.has(EntityTrait.ENEMY)
          && at.distanceSquared(living.location()) <= radius * radius && seen.add(living.uuid())
          && LanceShots.lanceable(this, owner, corpse, living)) {
        found.add(living);
      }
    }
    found.sort((LivingRef a, LivingRef b) -> Double.compare(a.location().distanceSquared(at),
        b.location().distanceSquared(at)));
    return found.size() > most ? new ArrayList<>(found.subList(0, most)) : found;
  }

  private static @Nullable PlayerRef owner(@Nullable EntityRef source) {
    if (source instanceof PlayerRef player) {
      return player;
    }
    return source instanceof ProjectileRef projectile && projectile.shooter() instanceof PlayerRef shooter ? shooter : null;
  }

  private record Death(LivingRef corpse, List<EffectInstance> effects) {
  }

  @ConfigDescription("A mob that dies with a harmful brew effect you gave it passes the effect on through your plague.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most mobs infected per death at levels 1, 2 and 3.", impact = "Higher values spread each effect to more mobs.")
    int[] targetsByLevel = {6, 7, 8};
    @ConfigDoc(value = "Blocks around the corpse in which mobs catch the effects, at levels 1, 2 and 3 (Plague Nova's spread radius).", impact = "Higher values reach mobs further away.")
    double[] radiusByLevel = {11D, 14D, 17D};
    @ConfigDoc(value = "Least ticks a spread effect lasts, at levels 1, 2 and 3 (Plague Nova's spread time). A longer remaining time is kept.", impact = "Higher values keep infected mobs afflicted longer.")
    int[] spreadTicksByLevel = {140, 180, 220};
    @ConfigDoc(value = "Most levels a spread effect may rise over the brewed potion, at levels 1, 2 and 3.", impact = "Higher values let the plague strengthen effects further.")
    int[] amplifierCapByLevel = {1, 1, 2};
    @ConfigDoc(value = "Generations an effect can jump through, at levels 1, 2 and 3.", impact = "Higher values let the plague chain further.")
    int[] generationsByLevel = {3, 3, 4};
    @ConfigDoc(value = "Longest a spread Levitation lasts, in ticks.", impact = "Higher values lift infected mobs for longer.")
    int levitationCapTicks = 60;
    @ConfigDoc(value = "Harmful effects that spread; instant effects never do.", impact = "Removing an entry stops that effect from spreading.")
    List<String> effects = List.of("minecraft:slowness", "minecraft:weakness", "minecraft:mining_fatigue",
        "minecraft:blindness", "minecraft:darkness", "minecraft:nausea", "minecraft:hunger", "minecraft:glowing",
        "minecraft:poison", "minecraft:wither", "minecraft:levitation");
  }
}
