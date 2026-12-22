package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Axes, first ability: every natural hostile mob a Sundering Cleave swing or a Worldsplitter return
 * strikes feeds you, up to a cap per swing, and a kill by that swing adds a little more, so Iron Stomach stays fed in
 * a crowd.
 */
public final class CleaversSupper extends PairAbility<CleaversSupper.Config> {
  static final String CUE = "cleavers_supper";
  private static final double MOUTH_HEIGHT = 1.45D;

  private final Map<UUID, Swing> swings = new ConcurrentHashMap<>();
  private Subscription cleaveHook = Subscription.NONE;
  private Subscription returnHook = Subscription.NONE;

  public CleaversSupper(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
    requires(SunderingCleave.ID, IronStomach.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().foodPerMobByLevel, level), 2), 1);
    statLore(v, Format.f(byLevel(getConfig().capPerSwingByLevel, level), 2), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    cleaveHook = SunderingCleave.onCleave((PlayerRef player, SunderingCleave.Cleave cleave) -> {
      List<LivingRef> struck = new ArrayList<>();
      struck.add(cleave.primary());
      struck.addAll(cleave.arcTargets());
      struck(player, struck);
    });
    returnHook = Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
      @Override
      public void returned(PlayerRef owner, List<LivingRef> passed) {
        struck(owner, passed);
      }
    });
  }

  @Override
  public void unregister() {
    cleaveHook.cancel();
    returnHook.cancel();
    swings.clear();
    super.unregister();
  }

  /** One swing or return pass struck {@code struck}. */
  void struck(PlayerRef player, List<LivingRef> struck) {
    if (!struck.isEmpty() && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, new Meal(List.copyOf(struck)));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Meal meal = context(Meal.class);
    if (meal == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = AdaptApi.clock().tick();
    Swing last = swings.get(player.uuid());
    if (last != null && now - last.tick < gapTicks()) {
      return Outcome.MISSED;
    }
    Set<UUID> seen = new HashSet<>();
    List<LivingRef> eaten = new ArrayList<>();
    for (LivingRef mob : meal.struck()) {
      if (seen.add(mob.uuid()) && edible(player, mob)) {
        eaten.add(mob);
      }
    }
    if (eaten.isEmpty()) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double food = Math.min(byLevel(getConfig().capPerSwingByLevel, level),
        eaten.size() * byLevel(getConfig().foodPerMobByLevel, level));
    HerbalismHungryHippo.feed(player, food, food);
    swings.put(player.uuid(), new Swing(now, seen));
    addStat(player, "herbalism.cleavers-supper.mobs-eaten", eaten.size());
    for (int index = 0; index < eaten.size() && index < Signature.ACCENT_CAP; index++) {
      cue(player, eaten.get(index), food, index == 0);
    }
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null) {
      return;
    }
    Swing swing = swings.get(killer.uuid());
    if (swing == null || swing.bonusPaid || AdaptApi.clock().tick() - swing.tick > getConfig().killWindowTicks
        || !swing.struck.contains(e.entity().uuid()) || !edibleKind(e.entity()) || getActiveLevel(killer) <= 0) {
      return;
    }
    swing.bonusPaid = true;
    AdaptApi.scheduler().runEntity(killer, () -> {
      if (killer.isOnline() && !killer.isDead()) {
        HerbalismHungryHippo.feed(killer, getConfig().killBonus, getConfig().killBonus);
        addStat(killer, "herbalism.cleavers-supper.kill-bonus", 1);
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    swings.remove(e.player().uuid());
  }

  private long gapTicks() {
    return (getConfig().swingGapMillis + 49L) / 50L;
  }

  /** A natural hostile mob the player may hurt: no players, pets, passive, claimed or farmed creatures. */
  private boolean edible(PlayerRef player, LivingRef mob) {
    return mob.isValid() && edibleKind(mob) && !TargetRules.claimed(mob) && !Mutations.farmed(player, mob)
        && TargetRules.harmable(this, player, mob);
  }

  private static boolean edibleKind(LivingRef mob) {
    return !(mob instanceof PlayerRef) && mob.has(EntityTrait.ENEMY) && mob.tameOwner() == null;
  }

  /** Crumbs fly from the struck mob to the player's mouth; the first of a swing carries the one eat sound. */
  private void cue(PlayerRef player, LivingRef mob, double food, boolean voice) {
    Loc from = FxAnchors.contact(mob, player.location());
    Vec3 mouth = player.location().position().add(0D, MOUTH_HEIGHT, 0D);
    FxArgs args = FxArgs.builder().entity("player", player.uuid()).integer("crumbs", (int) Math.ceil(food))
        .flag("voice", voice).build();
    HerbalismFidelity.cue(this, from, CUE, args, FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.line(Particles.dust(SkillMaterial.HERBALISM_ROOT, 0.6F), mouth.x(), mouth.y(), mouth.z(), 6)
          .burst(Particles.dust(SkillMaterial.AXES_BARK, 0.5F), 3, 0.15D);
      if (voice) {
        fx.sound(Sounds.ENTITY_GENERIC_EAT, 0.35F, 1.1F);
      }
    });
  }

  private record Meal(List<LivingRef> struck) {
  }

  private static final class Swing {
    private final long tick;
    private final Set<UUID> struck;
    private volatile boolean bonusPaid;

    private Swing(long tick, Set<UUID> struck) {
      this.tick = tick;
      this.struck = Set.copyOf(struck);
    }
  }

  @ConfigDescription("Each natural hostile mob a Sundering Cleave swing or a Worldsplitter return strikes feeds you, up to a cap per swing; a kill by the swing adds more.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Food and saturation each natural hostile mob struck restores, at levels 1, 2 and 3.", impact = "Higher values keep you fed with fewer mobs in the arc.")
    double[] foodPerMobByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most food and saturation one swing restores, at levels 1, 2 and 3.", impact = "Higher values pay more for a swing into a big crowd.")
    double[] capPerSwingByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Food and saturation added once when a mob the swing struck dies to you, on top of the cap.", impact = "Higher values reward finishing mobs.")
    double killBonus = 1D;
    @ConfigDoc(value = "Least time between two swings that feed you, in milliseconds.", impact = "Lower values let fast swings feed you more often.")
    long swingGapMillis = 600L;
    @ConfigDoc(value = "Ticks after a feeding swing in which a kill of a struck mob still adds the kill bonus.", impact = "Higher values credit kills that land a little later.")
    int killWindowTicks = 2;
  }
}
