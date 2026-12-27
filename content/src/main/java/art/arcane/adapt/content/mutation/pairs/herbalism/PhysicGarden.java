package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.upgraded.MasterDistiller;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Herbalism leading Brewing, third ability: a lingering potion the player throws onto soil or crops grows into a bed of
 * flowers instead of a cloud. Every pulse the bed gives each creature in it the potion's lasting effects for a few
 * seconds and its instant effects at half strength, under the same protection rules as any other area effect. Breaking
 * a flower, or the bed's life running out, ends it.
 */
public final class PhysicGarden extends PairAbility<PhysicGarden.Config> {
  static final String CUE = "physic_garden";
  static final String JOURNAL = "herbalism-brewing-physic-garden";
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id HEALING_FLOWER = Id.minecraft("poppy");
  private static final Id BOOST_FLOWER = Id.minecraft("cornflower");
  private static final Id HARM_FLOWER = Id.minecraft("allium");
  private static final List<Id> HEALING_EFFECTS = List.of(INSTANT_HEALTH, Id.minecraft("regeneration"),
      Id.minecraft("absorption"), Id.minecraft("health_boost"));
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private static final Rgb FALLBACK_TINT = new Rgb(150, 90, 200);

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, JOURNAL);
  private final Map<UUID, List<Garden>> gardens = new ConcurrentHashMap<>();

  public PhysicGarden(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("poppy"));
    requires(MasterDistiller.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeTicksByLevel, level) * 50L, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (UUID owner : List.copyOf(gardens.keySet())) {
      endAll(owner);
    }
    terrain.stop();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(LingeringPotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || Brews.effects(e.item()).isEmpty() || !rooting(e.cloud().location())) {
      return;
    }
    if (fire(player, null, e.cloud().location(), false, e)) {
      e.setCancelled(true);
      EntityRef cloud = e.cloud();
      AdaptApi.scheduler().runAt(cloud.location(), () -> {
        if (cloud.isValid()) {
          cloud.remove();
        }
      }, 1L);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LingeringPotionSplashEvent e = context(LingeringPotionSplashEvent.class);
    PlayerRef player = use.player();
    Loc ground = e == null ? null : e.cloud().location();
    List<EffectInstance> effects = e == null ? List.of() : Brews.effects(e.item());
    if (ground == null || ground.world() == null || effects.isEmpty()
        || !canBlockPlace(player, ground)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double radius = byLevel(getConfig().radiusByLevel, level);
    int life = byLevel(getConfig().lifeTicksByLevel, level);
    Id flower = flowerFor(effects);
    TreeMap<Integer, List<TemporaryTerrain.BlockChange>> waves = plan(ground, radius, flower);
    if (waves.isEmpty()) {
      return Outcome.MISSED;
    }
    Rgb tint = e.item().potionContents().map(PotionContents::color).orElse(FALLBACK_TINT);
    Garden garden = new Garden(player, ground, radius, effects, tint);
    List<TemporaryTerrain.BlockChange> first = waves.firstEntry().getValue();
    TemporaryTerrain.Lease seed = terrain.place(player, first, life + getConfig().growTicks, rules(garden));
    if (seed == null) {
      return Outcome.MISSED;
    }
    garden.leases.add(seed);
    List<Garden> mine = gardens.computeIfAbsent(player.uuid(), (UUID id) -> new CopyOnWriteArrayList<>());
    while (mine.size() >= byLevel(getConfig().gardensByLevel, level)) {
      end(mine.get(0));
    }
    mine.add(garden);
    int last = waves.lastKey();
    for (Map.Entry<Integer, List<TemporaryTerrain.BlockChange>> wave : waves.tailMap(waves.firstKey(), false).entrySet()) {
      int delay = Math.max(1, (int) Math.round(wave.getKey() * (double) getConfig().growTicks / Math.max(1, last)));
      List<TemporaryTerrain.BlockChange> changes = wave.getValue();
      AdaptApi.scheduler().runAt(ground, () -> {
        if (!garden.ended) {
          TemporaryTerrain.Lease lease = terrain.place(player, changes, life + getConfig().growTicks - delay, rules(garden));
          if (lease != null) {
            garden.leases.add(lease);
          }
        }
      }, delay);
    }
    garden.pulse = AdaptApi.scheduler().repeatAt(ground, () -> pulse(garden), getConfig().growTicks,
        getConfig().pulseTicks);
    AdaptApi.scheduler().runAt(ground, () -> end(garden), life + getConfig().growTicks);
    splash(player, ground, e.item());
    cue(garden, false);
    addStat(player, "herbalism.physic_garden.gardens", 1);
    return Outcome.QUIET;
  }

  private TemporaryTerrain.Rules rules(Garden garden) {
    return new TemporaryTerrain.Rules(false, true, 0, false, true, (BlockRef broken) -> end(garden));
  }

  /** Ground or crops where the cloud lands: soil below it, a crop or a plant in it. */
  private static boolean rooting(Loc at) {
    if (at.world() == null) {
      return false;
    }
    BlockRef block = at.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
    return HerbalismParts.SOIL.contains(block.relative(0, -1, 0).type()) || HerbalismGrowables.isCrop(block.type())
        || HerbalismGrowables.isCrop(block.relative(0, -1, 0).type());
  }

  private Id flowerFor(List<EffectInstance> effects) {
    if (Brews.anyHarmful(effects)) {
      return HARM_FLOWER;
    }
    return Brews.carries(effects, HEALING_EFFECTS) ? HEALING_FLOWER : BOOST_FLOWER;
  }

  /** Flower cells of the bed by growth wave, nearest the impact first; each column takes the first open cell on soil. */
  private TreeMap<Integer, List<TemporaryTerrain.BlockChange>> plan(Loc ground, double radius, Id flower) {
    WorldRef world = ground.world();
    BlockStateRef state = AdaptApi.platform().host().items().blockState(flower);
    int cx = ground.blockX();
    int cy = ground.blockY();
    int cz = ground.blockZ();
    int reach = (int) Math.ceil(radius);
    TreeMap<Integer, List<TemporaryTerrain.BlockChange>> waves = new TreeMap<>();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > radius || (distance > 0D && !sown(cx + dx, cz + dz))) {
          continue;
        }
        BlockRef cell = openCell(world, cx + dx, cy, cz + dz);
        if (cell != null) {
          int wave = (int) Math.floor(distance / Math.max(1D, radius) * getConfig().waves);
          waves.computeIfAbsent(wave, (Integer ignored) -> new ArrayList<>())
              .add(new TemporaryTerrain.BlockChange(cell, state));
        }
      }
    }
    return waves;
  }

  /** Whether a flower stands in this column, spread evenly but the same every time for the same ground. */
  private boolean sown(int x, int z) {
    int hash = ((x * 73_856_093) ^ (z * 19_349_663)) >>> 3;
    return (hash & 0xFF) < getConfig().flowerShare * 256D;
  }

  private BlockRef openCell(WorldRef world, int x, int y, int z) {
    for (int up = getConfig().climb; up >= -getConfig().drop; up--) {
      BlockRef cell = world.blockAt(x, y + up, z);
      boolean open = cell.isAir() || (!cell.isLiquid() && cell.isReplaceable());
      if (open && HerbalismParts.SOIL.contains(cell.relative(0, -1, 0).type())) {
        return cell;
      }
    }
    return null;
  }

  /** One pass: each creature in the bed gets what the rules allow, and the cue hums. */
  private void pulse(Garden garden) {
    if (garden.ended || !garden.owner.isOnline()) {
      end(garden);
      return;
    }
    garden.pulses++;
    boolean instants = (garden.pulses - 1) % getConfig().instantEveryPulses == 0;
    double radius = garden.radius;
    Loc center = garden.center;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, getConfig().verticalReach, radius)) {
      if (!(entity instanceof LivingRef living) || living.isDead() || !living.isValid()) {
        continue;
      }
      double dx = living.location().x() - center.x();
      double dz = living.location().z() - center.z();
      if (dx * dx + dz * dz > radius * radius) {
        continue;
      }
      Relation relation = relation(garden.owner, living);
      if (relation != Relation.NONE) {
        dose(garden, living, relation, instants);
      }
    }
    cue(garden, true);
  }

  private enum Relation {
    FRIEND, FOE, NONE
  }

  /** Friends are the owner, allies and their pets; foes are hostile mobs and players the region lets the owner fight. */
  private Relation relation(PlayerRef owner, LivingRef target) {
    if (target.uuid().equals(owner.uuid())) {
      return Relation.FRIEND;
    }
    Loc at = target.location();
    if (TargetRules.isAlly(owner, target)) {
      return target instanceof PlayerRef || canInteract(owner, at) ? Relation.FRIEND : Relation.NONE;
    }
    if (target instanceof PlayerRef) {
      return allows(ProtectionCheck.PVP, owner, at, target) && TargetRules.harmable(this, owner, target)
          ? Relation.FOE : Relation.NONE;
    }
    if (target.has(EntityTrait.ENEMY) && !TargetRules.claimed(target) && canInteract(owner, at)
        && TargetRules.harmable(this, owner, target)) {
      return Relation.FOE;
    }
    return Relation.NONE;
  }

  private void dose(Garden garden, LivingRef target, Relation relation, boolean instants) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    boolean friend = relation == Relation.FRIEND;
    for (EffectInstance effect : garden.effects) {
      boolean harmful = Brews.harmful(effect.type());
      if (harmful == friend) {
        continue;
      }
      if (registries.isInstantEffect(effect.type())) {
        if (instants) {
          instant(garden, target, effect);
        }
      } else {
        target.addEffect(EffectInstance.of(effect.type(), getConfig().effectTicks, effect.amplifier())
            .withParticles(false));
      }
    }
  }

  private void instant(Garden garden, LivingRef target, EffectInstance effect) {
    int scale = 1 << Math.min(getConfig().maxInstantAmplifier, effect.amplifier());
    if (INSTANT_HEALTH.equals(effect.type())) {
      target.heal(getConfig().healthPerLevel * scale * getConfig().instantShare);
    } else if (INSTANT_DAMAGE.equals(effect.type())) {
      target.damage(getConfig().damagePerLevel * scale * getConfig().instantShare, MAGIC, garden.owner);
    }
  }

  private void cue(Garden garden, boolean pulse) {
    FxArgs args = FxArgs.builder().number("radius", garden.radius).color("tint", garden.tint).flag("pulse", pulse)
        .integer("ticks", pulse ? getConfig().pulseVisualTicks : getConfig().growTicks + getConfig().pulseVisualTicks)
        .build();
    HerbalismFidelity.cue(this, garden.center, CUE, args, pulse ? FxPriority.AMBIENT : FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, garden.owner, (FxEmitter fx) -> {
          fx.ring(Particles.HAPPY_VILLAGER, Math.max(1D, garden.radius * 0.6D), 8, 0.2D);
        });
  }

  /** Paper leaves the breaking bottle out when the splash event is cancelled; mod servers still show it. */
  private void splash(PlayerRef thrower, Loc ground, ItemRef bottle) {
    if (AdaptApi.platform().host().family() != PlatformFamily.BUKKIT) {
      return;
    }
    Fx.now(this, ground, FxPriority.GAMEPLAY, FxKind.AESTHETIC, thrower)
        .particle(Particles.itemCrack(bottle), 8, 0D, 0.2D, 0D, 0.1D, 0.15D)
        .particle(BrewFx.swirl(BrewFx.color(bottle)), 32, 0D, 0.2D, 0D, 0.3D, 0.3D)
        .sound(SPLASH_BREAK, 1F, 0.95F);
  }

  /** Ends the bed: the flowers go, the pulse stops and the owner's slot frees. */
  private void end(Garden garden) {
    if (garden.ended) {
      return;
    }
    garden.ended = true;
    if (garden.pulse != null) {
      garden.pulse.cancel();
    }
    for (TemporaryTerrain.Lease lease : List.copyOf(garden.leases)) {
      lease.release();
    }
    List<Garden> mine = gardens.get(garden.owner.uuid());
    if (mine != null) {
      mine.remove(garden);
      if (mine.isEmpty()) {
        gardens.remove(garden.owner.uuid(), mine);
      }
    }
  }

  private void endAll(UUID owner) {
    List<Garden> mine = gardens.get(owner);
    if (mine != null) {
      for (Garden garden : List.copyOf(mine)) {
        end(garden);
      }
    }
  }

  private static final class Garden {
    private final PlayerRef owner;
    private final Loc center;
    private final double radius;
    private final List<EffectInstance> effects;
    private final Rgb tint;
    private final List<TemporaryTerrain.Lease> leases = new CopyOnWriteArrayList<>();
    private volatile TaskHandle pulse;
    private volatile boolean ended;
    private int pulses;

    private Garden(PlayerRef owner, Loc center, double radius, List<EffectInstance> effects, Rgb tint) {
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.effects = effects;
      this.tint = tint;
    }
  }

  @ConfigDescription("A lingering potion thrown onto soil or crops grows into a flower bed that keeps giving its effects for minutes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the bed in blocks at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How long the bed lasts in ticks at levels 1, 2 and 3.", impact = "Higher values keep the bed working longer.")
    int[] lifeTicksByLevel = {1200, 1800, 2400};
    @ConfigDoc(value = "Beds you may keep at once at levels 1, 2 and 3; a new one ends your oldest.", impact = "Higher values allow more beds.")
    int[] gardensByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks between pulses.", impact = "Lower values keep effects topped up more often at a small cost per bed.")
    int pulseTicks = 40;
    @ConfigDoc(value = "Ticks each pulse's lasting effects run for.", impact = "Higher values leave effects on creatures longer after they walk out.")
    int effectTicks = 80;
    @ConfigDoc(value = "Pulses between instant effects.", impact = "Higher values apply Healing and Harming less often.")
    int instantEveryPulses = 2;
    @ConfigDoc(value = "Share of an instant effect's normal strength each application has.", impact = "Higher values make Healing and Harming beds stronger.")
    double instantShare = 0.5D;
    @ConfigDoc(value = "Health Instant Health restores per level before the share applies.", impact = "Higher values heal more.")
    double healthPerLevel = 4D;
    @ConfigDoc(value = "Damage Instant Damage deals per level before the share applies.", impact = "Higher values hurt more.")
    double damagePerLevel = 6D;
    @ConfigDoc(value = "Highest amplifier an instant effect counts at.", impact = "Higher values let strong potions scale further.")
    int maxInstantAmplifier = 4;
    @ConfigDoc(value = "Ticks the bed takes to grow out to its full radius.", impact = "Higher values grow it more slowly.")
    int growTicks = 12;
    @ConfigDoc(value = "Growth waves from the impact to the rim.", impact = "Higher values grow the bed in finer rings.")
    int waves = 4;
    @ConfigDoc(value = "Share of columns that get a flower.", impact = "Higher values plant a denser bed.")
    double flowerShare = 0.65D;
    @ConfigDoc(value = "Blocks above the landing point a flower may stand.", impact = "Higher values follow rising ground.")
    int climb = 1;
    @ConfigDoc(value = "Blocks below the landing point a flower may stand.", impact = "Higher values follow falling ground.")
    int drop = 2;
    @ConfigDoc(value = "Blocks above and below the bed's centre that still count as inside it.", impact = "Higher values reach creatures standing on slopes.")
    double verticalReach = 2D;
    @ConfigDoc(value = "Ticks a pulse's mist stays drawn.", impact = "Purely visual.")
    int pulseVisualTicks = 16;
  }
}
