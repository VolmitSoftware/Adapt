package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Brewing, first ability: a harmful splash or lingering potion you throw puts every creature it doses
 * on your blood trail and gives Apex Predator's ramp a floor on it of one stack per harmful effect it carries, for as
 * long as those effects last.
 */
public final class MarkedDose extends PairAbility<MarkedDose.Config> {
  private static final double VANILLA_SPLASH_RADIUS = 4D;
  private static final long TICK_MILLIS = 50L;
  /** The dosed creatures each hunter holds a floor on. */
  private final Map<UUID, Map<UUID, Dose>> doses = playerState();
  /** Effects each nearby creature carried before a splash broke, keyed by the thrown potion. */
  private final Map<UUID, Map<LivingRef, Map<Id, Integer>>> before = new ConcurrentHashMap<>();

  public MarkedDose(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    requires(WitchsShelf.ID, ApexPredator.ID);
    setInterval(1000);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().perEffectStacks, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().playerShare * byLevel(getConfig().capByLevel, level), 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    doses.clear();
    before.clear();
    super.unregister();
  }

  /** Drops the floors of dosed creatures whose effects ended, were cleansed or whose creature is gone. */
  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      Map<UUID, Dose> mine = player == null ? null : doses.get(player.uuid());
      if (mine != null) {
        AdaptApi.scheduler().runEntity(player, () -> prune(player, mine, now));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Map<UUID, Dose> mine = doses.remove(e.player().uuid());
    if (mine != null) {
      mine.keySet().forEach((UUID target) -> HunterRamp.floor(e.player(), target, 0, 0L));
    }
  }

  /** Remembers who carried what before the vanilla splash and Witch's Shelf apply anything. */
  @Handle(priority = EventPriority.LOWEST)
  public void snapshot(PotionSplashEvent e) {
    if (!(e.potion().shooter() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0
        || harmfulTypes(e.effects()).isEmpty()) {
      return;
    }
    double radius = WitchsShelf.splashRadius(thrower, VANILLA_SPLASH_RADIUS);
    Map<LivingRef, Map<Id, Integer>> carried = new HashMap<>();
    for (EntityRef entity : e.potion().nearbyEntities(radius, radius / 2D, radius)) {
      if (entity instanceof LivingRef living) {
        carried.put(living, running(living, harmfulTypes(e.effects())));
      }
    }
    before.put(e.potion().uuid(), carried);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    Map<LivingRef, Map<Id, Integer>> carried = before.remove(e.potion().uuid());
    if (carried == null || e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower)) {
      return;
    }
    List<Id> types = harmfulTypes(e.effects());
    Set<LivingRef> reached = new LinkedHashSet<>();
    e.affected().forEach((LivingRef target, Double share) -> {
      if (share > 0D) {
        reached.add(target);
      }
    });
    Loc center = e.potion().location();
    Rgb color = colorOf(e);
    AdaptApi.scheduler().runEntity(thrower, () -> {
      for (Map.Entry<LivingRef, Map<Id, Integer>> entry : carried.entrySet()) {
        if (!reached.contains(entry.getKey()) && refreshed(entry.getKey(), types, entry.getValue())) {
          reached.add(entry.getKey());
        }
      }
      fire(thrower, null, center, false, new Splash(new ArrayList<>(reached), types, color));
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (e.isCancelled() || !(e.source() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    List<EffectInstance> effects = new ArrayList<>(e.customEffects());
    if (e.basePotion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(e.basePotion()));
    }
    List<Id> types = harmfulTypes(effects);
    if (types.isEmpty()) {
      return;
    }
    List<LivingRef> reached = new ArrayList<>(e.affected());
    Loc center = e.cloud().location();
    AdaptApi.scheduler().runEntity(thrower, () ->
        fire(thrower, null, center, false, new Splash(reached, types, SkillMaterial.BREWING_VAPOUR)));
  }

  @Override
  public Outcome run(BlockUse use) {
    Splash splash = context(Splash.class);
    PlayerRef player = use.player();
    if (splash == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int cap = (int) byLevel(getConfig().capByLevel, level);
    StalkersTrail stalkers = HunterKit.stalkers(player);
    long now = AdaptApi.clock().millis();
    int dosed = 0;
    for (LivingRef target : splash.targets()) {
      if (target.uuid().equals(player.uuid()) || !target.isValid() || target.isDead() || !canDamageTarget(player, target)) {
        continue;
      }
      Map<Id, Integer> active = running(target, splash.types());
      boolean human = target instanceof PlayerRef;
      int stacks = (int) Math.floor(Math.min(active.size() * getConfig().perEffectStacks, cap)
          * (human ? getConfig().playerShare : 1D));
      if (stacks <= 0) {
        continue;
      }
      long until = now + longest(active) * TICK_MILLIS;
      HunterRamp.floor(player, target.uuid(), stacks, until);
      HunterRamp.openAt(player, target, stacks);
      if (stalkers != null && !human) {
        stalkers.refresh(player, target);
      }
      Dose previous = doses.computeIfAbsent(player.uuid(), (UUID key) -> new ConcurrentHashMap<>())
          .put(target.uuid(), new Dose(target, splash.types(), until));
      dosed++;
      if (previous == null || previous.until() <= now) {
        cue(target, player, splash.color());
      }
    }
    if (dosed <= 0) {
      return Outcome.MISSED;
    }
    addStat(player, "hunter.marked-dose.creatures", dosed);
    return Outcome.QUIET;
  }

  private void cue(LivingRef target, PlayerRef player, Rgb color) {
    Loc mid = target.location().add(0D, target.height() * 0.5D, 0D);
    cue(mid, new FxCue(HunterPairCues.MARKED_DOSE, FxArgs.builder().color("color", color)
            .number("radius", Math.max(0.4D, target.width() * 0.8D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .dustRing(color, Math.max(0.4D, target.width() * 0.8D), 10, 0.7F)
            .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), 2, 0D, 0.4D, 0D, 0.1D, 0D)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.25F, 1.4F));
  }

  private void prune(PlayerRef player, Map<UUID, Dose> mine, long now) {
    mine.entrySet().removeIf((Map.Entry<UUID, Dose> entry) -> {
      Dose dose = entry.getValue();
      boolean live = dose.target().isValid() && !dose.target().isDead() && now < dose.until()
          && !running(dose.target(), dose.types()).isEmpty();
      if (!live) {
        HunterRamp.floor(player, entry.getKey(), 0, 0L);
      }
      return !live;
    });
  }

  /** Whether a creature outside vanilla's reach now carries a type from the splash that it did not before, or longer. */
  private static boolean refreshed(LivingRef target, List<Id> types, Map<Id, Integer> was) {
    Map<Id, Integer> now = running(target, types);
    for (Map.Entry<Id, Integer> entry : now.entrySet()) {
      Integer old = was.get(entry.getKey());
      if (old == null || entry.getValue() > old) {
        return true;
      }
    }
    return false;
  }

  private static Map<Id, Integer> running(LivingRef target, List<Id> types) {
    Map<Id, Integer> active = new HashMap<>();
    for (Id type : types) {
      EffectInstance effect = target.effect(type);
      if (effect != null) {
        active.put(type, effect.isInfinite() ? Integer.MAX_VALUE / 2 : effect.durationTicks());
      }
    }
    return active;
  }

  private static long longest(Map<Id, Integer> active) {
    long best = 0L;
    for (int ticks : active.values()) {
      best = Math.max(best, ticks);
    }
    return best;
  }

  private static List<Id> harmfulTypes(List<EffectInstance> effects) {
    List<Id> types = new ArrayList<>();
    for (EffectInstance effect : effects) {
      if (Brews.harmful(effect.type()) && !Brews.instant(effect.type()) && !types.contains(effect.type())) {
        types.add(effect.type());
      }
    }
    return types;
  }

  private static Rgb colorOf(PotionSplashEvent e) {
    Rgb color = e.item() == null ? null : e.item().potionContents().map(PotionContents::color).orElse(null);
    return color == null ? SkillMaterial.BREWING_VAPOUR : color;
  }

  private record Splash(List<LivingRef> targets, List<Id> types, Rgb color) {
  }

  private record Dose(LivingRef target, List<Id> types, long until) {
  }

  @ConfigDescription("A harmful splash or lingering potion you throw puts the creatures it doses on your blood trail and gives Apex Predator a floor on them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Apex Predator stacks the floor holds per harmful effect on the creature.", impact = "Higher values start the ramp higher on each dosed creature.")
    int perEffectStacks = 1;
    @ConfigDoc(value = "Highest floor a dosed creature can hold at levels 1, 2 and 3.", impact = "Higher values let heavier doses start the ramp higher.")
    int[] capByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of the floor a dosed player gets, rounded down.", impact = "Lower values weaken the floor against players.")
    double playerShare = 0.5D;
  }
}
