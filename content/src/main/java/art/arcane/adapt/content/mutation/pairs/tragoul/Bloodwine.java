package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * TragOul leading Brewing, third ability: in a fight, effects from potions you drank or splashed stop counting down
 * for as long as Crimson Tide's reservoir pays a little blood for each one, and Healing drunk at full health is banked
 * into the reservoir.
 */
public final class Bloodwine extends PairAbility<Bloodwine.Config> {
  private static final Set<EntityPotionEffectEvent.Cause> POTION_CAUSES = Set.of(
      EntityPotionEffectEvent.Cause.POTION_DRINK, EntityPotionEffectEvent.Cause.POTION_SPLASH,
      EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD);
  private static final double COST_EPSILON = 1.0E-9D;
  private static final ThreadLocal<Boolean> REFRESHING = ThreadLocal.withInitial(() -> false);

  private final Map<UUID, List<Id>> held = playerState();
  private final Map<UUID, Boolean> holding = playerState();

  public Bloodwine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
    requires(CrimsonTide.ID);
    setInterval(1_000L);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().costPerEffectByLevel, level), 1), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    held.clear();
    holding.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  /** Records which effects came from a drunk or splashed potion, and forgets any that something else replaced. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || REFRESHING.get() || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    UUID id = player.uuid();
    Id type = e.modifiedType();
    boolean added = e.action() == EntityPotionEffectEvent.Action.ADDED
        || e.action() == EntityPotionEffectEvent.Action.CHANGED;
    if (added && POTION_CAUSES.contains(e.cause()) && getActiveLevel(player) > 0 && !Brews.harmful(type)
        && !Brews.instant(type)) {
      List<Id> types = held.computeIfAbsent(id, (UUID ignored) -> new CopyOnWriteArrayList<>());
      if (!types.contains(type)) {
        types.add(type);
      }
      return;
    }
    List<Id> types = held.get(id);
    if (types != null) {
      types.remove(type);
    }
  }

  /** Healing drunk at full health is banked into the reservoir instead of wasted. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRegainHealthEvent e) {
    if (e.isCancelled() || e.reason() != EntityRegainHealthEvent.Reason.MAGIC || !(e.entity() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0 || player.health() < player.maxHealth() - COST_EPSILON) {
      return;
    }
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    if (tide != null && tide.isEnabled() && requirementsMet(player)) {
      tide.fill(player, e.amount());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.QUIET;
  }

  /** One second of the fight: pays for and extends every held effect the reservoir can afford. */
  void pulse(PlayerRef player) {
    int level = getActiveLevel(player);
    List<Id> types = held.get(player.uuid());
    if (level <= 0 || types == null || types.isEmpty() || !player.isOnline() || !requirementsMet(player)
        || !fighting(player)) {
      stopHolding(player);
      return;
    }
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    if (tide == null || !tide.isEnabled()) {
      return;
    }
    double cost = byLevel(getConfig().costPerEffectByLevel, level);
    List<EffectInstance> due = due(player, types);
    int affordable = cost <= 0D ? due.size() : (int) Math.floor(tide.blood(player) / cost + COST_EPSILON);
    if (due.isEmpty() || affordable <= 0) {
      stopHolding(player);
      return;
    }
    List<EffectInstance> paid = due.size() > affordable ? due.subList(0, affordable) : due;
    tide.draw(player, cost * paid.size());
    REFRESHING.set(true);
    try {
      for (EffectInstance effect : paid) {
        player.addEffect(EffectInstance.of(effect.type(), effect.durationTicks() + getConfig().holdTicks,
            effect.amplifier()).withAmbient(effect.ambient()).withParticles(effect.particles())
            .withIcon(effect.icon()));
      }
    } finally {
      REFRESHING.set(false);
    }
    boolean started = holding.put(player.uuid(), Boolean.TRUE) == null;
    Loc at = player.location();
    TragoulCues.play(this, at, TragOulDeclarations.CUE_BLOODWINE, FxArgs.builder().integer("phase", started ? 0 : 1)
        .integer("held", paid.size()).build(), FxPriority.AMBIENT, player,
        (FxEmitter fx) -> {
          if (started) {
            fx.sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.25F, 1.2F);
          }
        });
  }

  /** Whether the player dealt or took a real hit within the combat window. */
  boolean fighting(PlayerRef player) {
    long window = getConfig().combatWindowMillis;
    return CombatTag.since(player, CombatTag.Side.EITHER, false) <= window && CombatTag.inCombat(player, window);
  }

  /** Effects the player still carries that came from a potion and have time left to hold, up to the cap. */
  private List<EffectInstance> due(PlayerRef player, List<Id> types) {
    List<EffectInstance> due = new ArrayList<>();
    for (Id type : types) {
      EffectInstance effect = player.effect(type);
      if (effect == null) {
        types.remove(type);
      } else if (!effect.isInfinite() && effect.durationTicks() >= getConfig().minTicks
          && effect.durationTicks() <= getConfig().maxTicks && due.size() < getConfig().maxEffects) {
        due.add(effect);
      }
    }
    return due;
  }

  private void stopHolding(PlayerRef player) {
    holding.remove(player.uuid());
  }

  /** The effect types currently recorded as potion-caused for the player. */
  @Nullable List<Id> recorded(PlayerRef player) {
    List<Id> types = held.get(player.uuid());
    return types == null ? null : List.copyOf(types);
  }

  @ConfigDescription("In a fight, effects from potions you drank or splashed stop wearing off while Crimson Tide's reservoir pays for them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health of blood paid each second for every effect held, at levels 1, 2 and 3.", impact = "Higher values drain the reservoir faster.")
    double[] costPerEffectByLevel = {0.3D, 0.2D, 0.1D};
    @ConfigDoc(value = "Most effects held at once.", impact = "Higher values hold more buffs and cost more blood.")
    int maxEffects = 6;
    @ConfigDoc(value = "Milliseconds after your last hit dealt or taken that a fight still counts.", impact = "Higher values keep effects held longer after the last blow.")
    long combatWindowMillis = 10_000L;
    @ConfigDoc(value = "Ticks added to a held effect each second.", impact = "Higher values leave more time on held effects.")
    int holdTicks = 20;
    @ConfigDoc(value = "Least ticks an effect needs left to be held.", impact = "Higher values let nearly-over effects lapse.")
    int minTicks = 60;
    @ConfigDoc(value = "Most ticks an effect may have left and still be held.", impact = "Higher values hold longer effects too.")
    int maxTicks = 12_000;
  }
}
