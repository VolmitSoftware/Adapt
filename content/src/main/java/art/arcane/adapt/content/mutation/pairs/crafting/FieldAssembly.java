package art.arcane.adapt.content.mutation.pairs.crafting;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.golemancy.TemporaryGolem;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * Crafting leading Golemancy, second ability: sneak and right-click the ground with the Artificer's Crook to bolt an
 * unbound iron sentinel together there from carried ingots. It fights mobs near you, never players, and falls apart after a
 * while, leaving nothing behind.
 */
public final class FieldAssembly extends PairAbility<FieldAssembly.Config> {
  private static final Id IRON_INGOT = Id.minecraft("iron_ingot");
  private static final Predicate<ItemRef> INGOT = (ItemRef item) -> IRON_INGOT.equals(item.type());
  private final Id exclusion = Id.adapt("crafting/field_assembly");
  private final Map<UUID, Sentinel> standing = new ConcurrentHashMap<>();

  public FieldAssembly(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chipped_anvil"));
  }

  @Override
  protected void onRuntimeActivated() {
    GolemancyRuntime.exclude(exclusion, (EntityRef entity) -> entity != null && standing.containsKey(entity.uuid()));
  }

  @Override
  public void unregister() {
    GolemancyRuntime.clearExclusion(exclusion);
    for (Sentinel sentinel : Map.copyOf(standing).values()) {
      sentinel.golem().remove();
      sentinel.end();
    }
    standing.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().ingotsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lifetimeTicksByLevel, level) * 50L, 0), 2);
    statLore(v, byLevel(getConfig().maxActiveByLevel, level), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  /**
   * The crook claims sneaking left clicks for its signals, so the sentinel is built on a sneaking right click on the
   * ground; containers keep their home chest link.
   */
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND
        || e.clickedBlock() == null || e.clickedBlock().container() != null
        || !player.isSneaking() || !crook(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !UseDebounce.mayUse(e)) {
      return;
    }
    UseDebounce.bound(e);
    e.setCancelled(true);
    BlockRef ground = e.clickedBlock();
    fire(player, null, ground.location().add(0.5D, 1D, 0.5D), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    Config config = getConfig();
    int level = use.level();
    if (active(owner.uuid()) >= byLevel(config.maxActiveByLevel, level)) {
      HudStatus.show(owner, TextFormat.RED + text(owner, "standing"));
      return Outcome.MISSED;
    }
    int cost = byLevel(config.ingotsByLevel, level);
    int taken = CarriedSupply.take(owner, INGOT, cost);
    if (taken < cost) {
      if (taken > 0) {
        Refunds.give(owner, IRON_INGOT, taken);
      }
      HudStatus.show(owner, TextFormat.RED + Text.key(PairMessages.signatureKey(getSlot()) + ".no_ingots")
          .with("count", String.valueOf(cost)).resolve(owner));
      return Outcome.MISSED;
    }
    Loc at = use.center() == null ? owner.location() : use.center();
    if (!at.sameWorld(owner.location()) || at.distanceSquared(owner.location()) > config.reach * config.reach) {
      Refunds.give(owner, IRON_INGOT, cost);
      return Outcome.MISSED;
    }
    int lifetime = byLevel(config.lifetimeTicksByLevel, level);
    MobRef golem = TemporaryGolem.spawn(owner, at, config.health, config.attack, lifetime * 50L, GolemCoreType.GUARDIAN);
    if (golem == null) {
      Refunds.give(owner, IRON_INGOT, cost);
      return Outcome.MISSED;
    }
    Sentinel sentinel = new Sentinel(owner.uuid(), golem);
    standing.put(golem.uuid(), sentinel);
    watch(sentinel, lifetime);
    cue(golem, new FxCue(CraftingPairCues.FIELD_ASSEMBLY, FxArgs.builder().text("kind", "assemble")
            .vector("from", owner.location().position().subtract(golem.location().position()))
            .integer("ingots", cost).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.particle(Particles.itemCrack(AdaptApi.platform().host().items().create(IRON_INGOT)),
                config.fallbackParts, 0.4D, 1.0D, 0.4D, 0.05D, 0D)
            .chord(Sounds.ENTITY_IRON_GOLEM_REPAIR, 1.0F, 1.0F, Sounds.BLOCK_ANVIL_USE, 0.3F, 1.4F));
    HudStatus.cooldown(owner, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** It hunts mobs only: a player it is set on is dropped as a target. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (standing.containsKey(e.entity().uuid()) && e.target() instanceof PlayerRef) {
      e.setCancelled(true);
    }
  }

  /** It never hurts a player, nor a creature the owner may not hurt here. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Sentinel sentinel = standing.get(e.damager().uuid());
    if (sentinel == null) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(sentinel.owner());
    if (owner == null || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef
        || !TargetRules.harmable(this, owner, victim)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    Sentinel sentinel = standing.get(e.entity().uuid());
    if (sentinel != null) {
      e.drops().clear();
      e.setDroppedExp(0);
      fallApart(sentinel, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID quitter = e.player().uuid();
    for (Sentinel sentinel : Map.copyOf(standing).values()) {
      if (sentinel.owner().equals(quitter)) {
        sentinel.golem().remove();
        sentinel.end();
        standing.remove(sentinel.golem().uuid(), sentinel);
      }
    }
  }

  private void watch(Sentinel sentinel, int lifetime) {
    MobRef golem = sentinel.golem();
    int step = Math.max(1, getConfig().watchTicks);
    Runnable gone = () -> fallApart(sentinel, false);
    sentinel.task(AdaptApi.scheduler().repeatEntity(golem, () -> {
      if (!golem.isValid() || golem.isDead()) {
        gone.run();
      } else if (sentinel.age(step) >= lifetime) {
        fallApart(sentinel, true);
      }
    }, step, step, gone));
  }

  /** It slumps where it stands and goes, with nothing left behind. */
  private void fallApart(Sentinel sentinel, boolean expired) {
    if (!sentinel.end()) {
      return;
    }
    standing.remove(sentinel.golem().uuid(), sentinel);
    MobRef golem = sentinel.golem();
    Loc at = golem.location();
    PlayerRef owner = AdaptApi.platform().host().player(sentinel.owner());
    if (at != null && at.world() != null) {
      cue(at, new FxCue(CraftingPairCues.FIELD_ASSEMBLY, FxArgs.builder().text("kind", "slump")
              .vector("from", Vec3.ZERO).integer("ingots", 0).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter fx) -> fx.particle(Particles.itemCrack(AdaptApi.platform().host().items().create(IRON_INGOT)),
                  getConfig().fallbackParts, 0.4D, 0.6D, 0.4D, 0.05D, 0D)
              .sound(Sounds.ENTITY_IRON_GOLEM_DEATH, 0.4F, 1.1F));
    }
    if (expired && golem.isValid()) {
      golem.remove();
    }
  }

  int active(UUID owner) {
    int count = 0;
    for (Sentinel sentinel : standing.values()) {
      count += sentinel.owner().equals(owner) ? 1 : 0;
    }
    return count;
  }

  private static boolean crook(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && GolemItems.kindOf(item).filter((GolemItemKind kind) -> kind == GolemItemKind.CROOK).isPresent();
  }

  private String text(PlayerRef player, String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key).resolve(player);
  }

  private static final class Sentinel {
    private final UUID owner;
    private final MobRef golem;
    private final AtomicBoolean ended = new AtomicBoolean();
    private int age;
    private volatile TaskHandle task;

    Sentinel(UUID owner, MobRef golem) {
      this.owner = owner;
      this.golem = golem;
    }

    UUID owner() {
      return owner;
    }

    MobRef golem() {
      return golem;
    }

    int age(int ticks) {
      age += ticks;
      return age;
    }

    void task(TaskHandle task) {
      this.task = task;
    }

    /** True the first time only, and stops the watch. */
    boolean end() {
      if (!ended.compareAndSet(false, true)) {
        return false;
      }
      TaskHandle watch = task;
      if (watch != null) {
        watch.cancel();
      }
      return true;
    }
  }

  @ConfigDescription("Sneak and right-click the ground with the Artificer's Crook to assemble an iron sentinel there from carried ingots. It fights mobs near you for a while, then falls apart.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Iron ingots one sentinel costs at levels 1, 2 and 3, from your inventory and then your backpacks.", impact = "Lower values make sentinels cheaper.")
    int[] ingotsByLevel = {9, 7, 5};
    @ConfigDoc(value = "Ticks a sentinel stands at levels 1, 2 and 3.", impact = "Higher values keep it fighting longer.")
    int[] lifetimeTicksByLevel = {400, 600, 900};
    @ConfigDoc(value = "Sentinels you may have standing at once at levels 1, 2 and 3.", impact = "Higher values allow more at a time.")
    int[] maxActiveByLevel = {1, 1, 2};
    @ConfigDoc(value = "Sentinel health, as a vanilla iron golem's.", impact = "Higher values make it harder to kill.")
    double health = 100D;
    @ConfigDoc(value = "Sentinel attack damage, as a vanilla iron golem's.", impact = "Higher values make its hits harder.")
    double attack = 15D;
    @ConfigDoc(value = "Farthest blocks from you the clicked ground may be.", impact = "Higher values build it farther away.")
    double reach = 6D;
    @ConfigDoc(value = "Ticks between checks of the sentinel's life.", impact = "Higher values let it fall apart a little later.")
    int watchTicks = 10;
    @ConfigDoc(value = "Iron flakes drawn for players without the Adapt client.", impact = "Higher values draw more flakes.")
    int fallbackParts = 12;

    public Config() {
      cooldownMillisByLevel = new long[] {60_000L, 45_000L, 30_000L};
    }
  }
}
