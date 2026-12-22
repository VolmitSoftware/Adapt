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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismParts;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Herbalism, second ability: while Wildgrowth's aura runs, hostile creatures near you that stand on or
 * beside a plant are seized by roots rising from it, put on your blood trail, and given an extra Apex Predator stack on
 * each of your hits while they hold. A creature is caught once per recatch window; a pulse takes a limited number.
 */
public final class BrambleGround extends PairAbility<BrambleGround.Config> {
  private static final Id BRAMBLE_SOUND = Id.minecraft("block.roots.place");
  private static final long MILLIS_PER_TICK = 50L;
  private final Map<UUID, Long> nextPulse = playerState();
  /** Creature to the time it may be caught again. */
  private final Map<UUID, Long> recatch = new ConcurrentHashMap<>();
  /** Creature to the owner whose roots hold it, read by the Apex step bonus. */
  private final Map<UUID, UUID> held = new ConcurrentHashMap<>();
  private Subscription bonus = Subscription.NONE;

  public BrambleGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
    requires(Wildgrowth.ID, StalkersTrail.ID);
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * MILLIS_PER_TICK, 1), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    bonus = ApexPredator.stepBonus(this::extraStacks);
  }

  @Override
  public void unregister() {
    bonus.cancel();
    recatch.clear();
    held.clear();
    super.unregister();
  }

  private int extraStacks(PlayerRef player, EntityRef target) {
    UUID owner = held.get(target.uuid());
    if (owner == null || !owner.equals(player.uuid())) {
      return 0;
    }
    if (!(target instanceof LivingRef living) || !Roots.rooted(living)) {
      held.remove(target.uuid());
      return 0;
    }
    return getActiveLevel(player) > 0 ? getConfig().extraStacks : 0;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    recatch.values().removeIf((Long until) -> until <= now);
    Wildgrowth wildgrowth = PairAbility.owned(Wildgrowth.ID, Wildgrowth.class);
    if (wildgrowth == null) {
      return;
    }
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      int level = getActiveLevel(player);
      Long due = nextPulse.get(player.uuid());
      if (level > 0 && (due == null || due <= now) && requirementsMet(player) && wildgrowth.active(player)) {
        nextPulse.put(player.uuid(), now + getConfig().pulseTicks * MILLIS_PER_TICK);
        AdaptApi.scheduler().runAt(player.location(), () -> pulse(player, level));
      }
    }
  }

  private void pulse(PlayerRef player, int level) {
    double radius = byLevel(getConfig().radiusByLevel, level);
    List<LivingRef> prey = new ArrayList<>();
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof LivingRef creature && !creature.isDead() && HunterSnares.rootable(creature)
          && creature.location().sameWorld(player.location())
          && creature.location().distanceSquared(player.location()) <= radius * radius
          && !recatch.containsKey(creature.uuid())) {
        prey.add(creature);
      }
    }
    prey.sort(Comparator.comparingDouble((LivingRef creature) -> creature.location().distanceSquared(player.location())));
    int caught = 0;
    for (LivingRef creature : prey) {
      if (caught >= getConfig().maxPerPulse) {
        return;
      }
      BlockRef plant = HerbalismParts.plantNear(creature.location(), getConfig().plantReach, player);
      if (plant != null && fire(player, creature, creature.location(), false, plant)) {
        caught++;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef creature = use.target();
    BlockRef plant = context(BlockRef.class);
    if (creature == null || plant == null
        || !Roots.apply(this, creature, byLevel(getConfig().rootTicksByLevel, use.level()), player, 0D)) {
      return Outcome.MISSED;
    }
    recatch.put(creature.uuid(), AdaptApi.clock().millis() + getConfig().recatchMillis);
    held.put(creature.uuid(), player.uuid());
    StalkersTrail stalkers = HunterKit.stalkers(player);
    if (stalkers != null) {
      stalkers.refresh(player, creature);
    }
    int ticks = byLevel(getConfig().rootTicksByLevel, use.level());
    cue(creature.location(), new FxCue(HunterPairCues.BRAMBLE_GROUND, FxArgs.builder()
            .id("block", plant.type()).integer("ticks", ticks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.SPORE_BLOSSOM_AIR, 4, 0D, 0.4D, 0D, 0.3D, 0.01D)
            .dustBurst(SkillMaterial.HERBALISM_ROOT, 6, 0.3D, 0.8F)
            .sound(BRAMBLE_SOUND, 0.7F, 0.8F));
    addStat(player, "hunter.bramble-ground.roots", 1);
    return Outcome.QUIET;
  }

  @ConfigDescription("While Wildgrowth's aura runs, hostile creatures near you that stand on or beside plants are rooted, put on your blood trail and ramp faster under your hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you creatures are seized at levels 1, 2 and 3, in blocks.", impact = "Higher values reach creatures farther out.")
    double[] radiusByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Ticks between pulses.", impact = "Lower values seize creatures more often.")
    int pulseTicks = 40;
    @ConfigDoc(value = "How long a creature stays rooted at levels 1, 2 and 3, in ticks.", impact = "Higher values hold prey longer.")
    int[] rootTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Milliseconds before the same creature can be rooted again.", impact = "Higher values leave a creature free for longer between roots.")
    long recatchMillis = 8_000L;
    @ConfigDoc(value = "Most creatures one pulse roots.", impact = "Higher values root bigger packs at once.")
    int maxPerPulse = 6;
    @ConfigDoc(value = "How far from the creature a plant may stand for its roots to rise, in blocks.", impact = "Higher values find plants farther from the creature.")
    double plantReach = 1D;
    @ConfigDoc(value = "Apex Predator stacks added to each of your hits on a rooted creature.", impact = "Higher values climb the ramp faster on held prey.")
    int extraStacks = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
