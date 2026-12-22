package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityCombustByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Herbalism leading Nether, third ability: a mob burning from your fire passes it every second through the plants to
 * other hostile mobs standing in plants nearby, a few generations deep. No block changes, so crops and claims stay as
 * they were.
 */
public final class KindlingField extends PairAbility<KindlingField.Config> {
  static final String CUE = "kindling_field";
  private static final Id ON_FIRE = Id.minecraft("on_fire");
  private static final Set<Id> NYLIUM = Set.of(Id.minecraft("crimson_nylium"), Id.minecraft("warped_nylium"));

  private final Map<UUID, Source> sources = new ConcurrentHashMap<>();
  private Subscription ignites = Subscription.NONE;

  public KindlingField(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_nylium"));
    requires(Brimstone.ID);
    setInterval(1_000L);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().arriveDamageByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    ignites = Brimstone.onIgnite((PlayerRef player, LivingRef mob) -> lit(player, mob));
  }

  @Override
  public void unregister() {
    ignites.cancel();
    sources.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityCombustByEntityEvent e) {
    EntityRef combuster = e.combuster();
    if (combuster instanceof ProjectileRef shot) {
      combuster = shot.shooter();
    }
    if (combuster instanceof PlayerRef player && e.entity() instanceof LivingRef mob && e.ticks() > 0) {
      lit(player, mob);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    sources.remove(e.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID owner = e.player().uuid();
    sources.values().removeIf((Source source) -> source.owner.uuid().equals(owner));
  }

  /** A fresh ignition by the player starts a new chain at the first generation. */
  private void lit(PlayerRef player, LivingRef mob) {
    int level = getActiveLevel(player);
    if (!isRuntimeRegistered() || level <= 0 || mob instanceof PlayerRef || !mob.has(EntityTrait.ENEMY)) {
      return;
    }
    Source old = sources.get(mob.uuid());
    if (old == null || old.generation > 0) {
      sources.put(mob.uuid(), new Source(player, mob, 0, new AtomicInteger(byLevel(getConfig().capByLevel, level))));
    }
  }

  @Override
  public void onTick() {
    for (Map.Entry<UUID, Source> entry : sources.entrySet()) {
      Source source = entry.getValue();
      LivingRef mob = source.mob;
      if (!mob.isValid() || mob.isDead() || !NetherBurn.burningOrSeared(mob) || wet(mob)) {
        sources.remove(entry.getKey(), source);
      } else if (source.generation < getConfig().generations && plants(mob)) {
        AdaptApi.scheduler().runEntity(mob, () -> fire(source.owner, mob, mob.location(), false, source));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Source source = context(Source.class);
    PlayerRef owner = use.player();
    if (source == null || !sources.containsKey(source.mob.uuid()) || source.chain.get() <= 0) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double radius = byLevel(getConfig().radiusByLevel, level);
    Loc from = source.mob.location();
    Box box = Box.around(from.position(), radius, radius, radius);
    List<LivingRef> caught = new ArrayList<>();
    for (EntityRef entity : from.world().entitiesIn(box, (EntityRef found) -> found instanceof LivingRef)) {
      LivingRef mob = (LivingRef) entity;
      if (source.chain.get() - caught.size() <= 0) {
        break;
      }
      if (candidate(owner, source, mob, from, radius)) {
        caught.add(mob);
      }
    }
    if (caught.isEmpty()) {
      return Outcome.MISSED;
    }
    source.chain.addAndGet(-caught.size());
    int ticks = byLevel(getConfig().igniteTicksByLevel, level);
    double arrive = byLevel(getConfig().arriveDamageByLevel, level);
    for (LivingRef mob : caught) {
      mob.setFireTicks(Math.max(mob.fireTicks(), ticks));
      NetherBurn.markIgnited(mob, owner);
      mob.damage(arrive, ON_FIRE, owner);
      sources.put(mob.uuid(), new Source(owner, mob, source.generation + 1, source.chain));
      Vec3 to = mob.location().position().subtract(from.position());
      HerbalismFidelity.cue(this, from, CUE, FxArgs.builder().vector("to", to).integer("generation", source.generation + 1)
              .build(), FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
              .line(Particles.SMALL_FLAME, to.x(), to.y(), to.z(), Math.max(3, (int) Math.ceil(to.length() * 2D)))
              .sound(Sounds.ENTITY_BLAZE_SHOOT, 0.25F, 1.4F));
    }
    addStat(owner, "herbalism.kindling_field.caught", caught.size());
    return Outcome.QUIET;
  }

  private boolean candidate(PlayerRef owner, Source source, LivingRef mob, Loc from, double radius) {
    return mob != source.mob && !(mob instanceof PlayerRef) && mob.isValid() && !mob.isDead()
        && mob.has(EntityTrait.ENEMY) && !mob.fireImmune() && !sources.containsKey(mob.uuid())
        && mob.location().distance(from) <= radius && !TargetRules.claimed(mob)
        && TargetRules.harmable(this, owner, mob) && plants(mob) && !wet(mob);
  }

  private static boolean wet(LivingRef mob) {
    Loc at = mob.location();
    return mob.isInWater()
        || mob.world().isRainingAt(at.blockX(), (int) Math.floor(at.y() + mob.height()), at.blockZ());
  }

  /** Standing in a plant, or on nylium or a leaf canopy. */
  private static boolean plants(LivingRef mob) {
    Loc at = mob.location();
    BlockRef feet = mob.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
    BlockRef below = feet.relative(0, -1, 0);
    return HerbalismParts.isPlant(feet.type()) || NYLIUM.contains(below.type()) || NYLIUM.contains(feet.type())
        || HerbalismParts.isPlant(below.type()) && below.type().path().endsWith("leaves");
  }

  private record Source(PlayerRef owner, LivingRef mob, int generation, AtomicInteger chain) {
  }

  @ConfigDescription("Mobs you set alight pass the fire through plants to other mobs standing in plants.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around a burning mob the fire reaches at levels 1, 2 and 3.", impact = "Higher values reach farther mobs.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Ticks a mob the fire reaches burns at levels 1, 2 and 3.", impact = "Higher values burn longer.")
    int[] igniteTicksByLevel = {80, 100, 120};
    @ConfigDoc(value = "Fire damage a mob takes the moment the fire reaches it at levels 1, 2 and 3.", impact = "Higher values hurt more on arrival.")
    double[] arriveDamageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Generations the fire passes on from the mob you lit; the mob you lit is the first.", impact = "Higher values let the fire run further.")
    int generations = 3;
    @ConfigDoc(value = "Most mobs one lit mob's chain catches at levels 1, 2 and 3.", impact = "Higher values light bigger packs.")
    int[] capByLevel = {12, 16, 20};
  }
}
