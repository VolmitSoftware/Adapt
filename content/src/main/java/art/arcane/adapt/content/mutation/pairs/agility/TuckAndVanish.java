package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Stealth, third ability: a roll leaves a decoy where you hit the ground, and you roll on unseen while
 * the mobs hunting you go for the copy.
 */
public final class TuckAndVanish extends PairAbility<TuckAndVanish.Config> {
  private static final Id CUE_TUCK = Id.adapt("agility/tuck_and_vanish");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(this,
      (PlayerRef player) -> getActiveLevel(player) > 0,
      (PlayerRef player) -> fire(player, null, player.location(), false, Slide.START));
  private final Map<UUID, Set<UUID>> lost = playerState();
  private final AgilityMoves.RollSpotter rolls = new AgilityMoves.RollSpotter();

  public TuckAndVanish(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_helmet"));
  }

  private enum Slide { START }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player && lost.getOrDefault(player.uuid(), Set.of()).contains(e.entity().uuid())
        && getActiveLevel(player) > 0) {
      e.setCancelled(true);
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().unseenTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().slideTicksByLevel, level) * 50L, 1), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      rolls.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && rolls.rolled(e) >= 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    boolean sliding = context(Slide.class) != null;
    int ticks = sliding ? byLevel(getConfig().slideTicksByLevel, use.level())
        : (int) byLevel(getConfig().unseenTicksByLevel, use.level());
    if (sliding) {
      loseHunters(player);
    } else {
      StealthShadowDecoy shadows = owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
      if (shadows == null || shadows.spawnDouble(this, player, player.location(), ticks, getConfig().hunterRadius,
          (MobRef mob) -> hunts(mob, player) && !LoseTarget.seesThrough(mob), 3) == null) {
        return Outcome.MISSED;
      }
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    StealthVeil.apply(player, ticks, 0);
    cue(player.location(), AgilityMoves.cue(CUE_TUCK, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, fx -> fx
        .burst(Particles.SMOKE, 1, 0.07D)
        .sound(Sounds.BLOCK_WOOL_BREAK, 0.2F, 0.8F));
    return Outcome.lasting(player, ticks);
  }

  private void loseHunters(PlayerRef player) {
    Set<UUID> nearby = new HashSet<>();
    double radius = getConfig().slideRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob && !LoseTarget.seesThrough(mob)
          && mob.location().distance(player.location()) <= radius) {
        nearby.add(mob.uuid());
        if (hunts(mob, player)) {
          AdaptApi.scheduler().runEntity(mob, () -> {
            if (hunts(mob, player)) {
              LoseTarget.dropOwned(mob);
              LostTargetGoal.start(mob, getConfig().searchTicks);
            }
          });
        }
      }
    }
    if (!nearby.isEmpty()) {
      UUID id = player.uuid();
      Set<UUID> targets = Set.copyOf(nearby);
      lost.put(id, targets);
      AdaptApi.scheduler().runEntity(player, () -> lost.remove(id, targets), getConfig().searchTicks);
    }
  }

  /** Whether {@code mob} hunts {@code player}: the hunters the decoy draws, as the roll turns them on it. */
  public static boolean hunts(MobRef mob, PlayerRef player) {
    LivingRef target = mob.target();
    return target != null && target.uuid().equals(player.uuid());
  }

  @ConfigDescription("Slide to lose nearby hunters or roll to draw them to a decoy. Both hide you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Invisibility after a slide at each level, in ticks.", impact = "Higher values give longer to escape.")
    int[] slideTicksByLevel = {30, 40, 60};
    @ConfigDoc(value = "Radius of the slide in blocks.", impact = "Higher values reach more pursuers.")
    double slideRadius = 12D;
    @ConfigDoc(value = "How long nearby mobs cannot pick the player back up, in ticks.", impact = "Higher values extend the search.")
    int searchTicks = 20;
    @ConfigDoc(value = "Ticks you stay unseen and the decoy stands, at levels 1, 2 and 3.", impact = "Higher values give you longer to slip away.")
    long[] unseenTicksByLevel = {20L, 30L, 40L};
    @ConfigDoc(value = "Radius in which hunters are drawn to the decoy, in blocks.", impact = "Higher values fool more of them.")
    double hunterRadius = 16D;

    public Config() {
      cooldownMillisByLevel = new long[]{16_000L, 12_000L, 8_000L};
    }
  }
}
