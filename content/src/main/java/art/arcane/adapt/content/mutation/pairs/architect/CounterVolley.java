package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PlayerPlacements;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Architect leading Blocking, third ability: every hit the shield blocks from a living attacker loads one brick; a
 * Mirror Guard cancel, or a block while fully loaded, throws every loaded brick back at the attacker or its shooter on
 * Brickbat's arc, heaviest first, from hotbar stacks other than the held one, the off hand's type and any stack built
 * from in the last few seconds. The load is lost a few seconds after the last block.
 */
public final class CounterVolley extends PairAbility<CounterVolley.Config> {
  private static final String LANG = "mutated.signature.architect.blocking.third.";
  private static final int HOTBAR = 9;
  /** Throws the lightest bricks first instead of the heaviest. */
  public static final PlayerPreference<CommonPreferences.Toggle> LIGHTEST_FIRST = CommonPreferences.toggle("lightest-first",
      Text.key(LANG + "lightest_first"), CommonPreferences.Toggle.OFF);
  private final PlayerPlacements placed = new PlayerPlacements("architect-blocking-volley", 256);
  private final Map<UUID, Load> loads = playerState();
  private final Map<UUID, EntityDamageByEntityEvent> counted = playerState();
  private final Map<UUID, FxAttach> shown = playerState();
  private Subscription blocks = Subscription.NONE;
  private Subscription cancels = Subscription.NONE;

  public CounterVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
  }

  private record Load(int count, long last) {
  }

  private record Volley(LivingRef target) {
  }

  @Override
  protected void onRuntimeActivated() {
    blocks = MirrorGuard.onBlocked(this::blocked);
    cancels = MirrorGuard.onCancel(this::cancelled);
  }

  @Override
  public void unregister() {
    blocks.cancel();
    cancels.cancel();
    for (FxAttach attach : shown.values()) {
      attach.end();
    }
    shown.clear();
    super.unregister();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, LIGHTEST_FIRST);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Integer.toString(byLevel(getConfig().maxLoadByLevel, level)), 1);
    statLore(v, "x" + Format.f(byLevel(getConfig().heftMultiplierByLevel, level), 1), 2);
    statLore(v, Format.f(getConfig().maxDamagePerBrick, 0), 3);
    statLore(v, Format.f(getConfig().playerVolleyCap, 0), 4);
    statLore(v, Format.f(getConfig().range, 0), 5);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled() && getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  private void cancelled(PlayerRef player, EntityDamageByEntityEvent hit) {
    counted.put(player.uuid(), hit);
    load(player, hit, true);
  }

  private void blocked(PlayerRef player, EntityDamageByEntityEvent hit) {
    if (counted.get(player.uuid()) != hit) {
      load(player, hit, false);
    }
  }

  /** Loads one brick for the blocked hit; a perfect guard, or a block at full load, fires the volley. */
  private void load(PlayerRef player, EntityDamageByEntityEvent hit, boolean perfect) {
    int level = getActiveLevel(player);
    // Mirror Guard has already turned a reflected shot's shooter to the defender, so the causing entity comes first.
    LivingRef attacker = hit.causingEntity() instanceof LivingRef causer ? causer : BlockingParry.attacker(hit.damager());
    if (level <= 0 || attacker == null || attacker.uuid().equals(player.uuid())) {
      return;
    }
    long now = System.currentTimeMillis();
    int most = byLevel(getConfig().maxLoadByLevel, level);
    int held = loaded(player, now);
    boolean full = held >= most;
    Load load = new Load(Math.min(most, held + 1), now);
    loads.put(player.uuid(), load);
    if (perfect || full) {
      fire(player, attacker, attacker.location(), false, new Volley(attacker));
      return;
    }
    show(player, load.count(), most);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (loads.get(player.uuid()) == load) {
        clear(player);
      }
    }, (int) (getConfig().loadDecayMillis / 50L) + 1);
  }

  /** Bricks loaded now, none once the load has decayed. */
  int loaded(PlayerRef player, long now) {
    Load load = loads.get(player.uuid());
    return load == null || now - load.last() > getConfig().loadDecayMillis ? 0 : load.count();
  }

  @Override
  public Outcome run(BlockUse use) {
    Volley volley = context(Volley.class);
    PlayerRef player = use.player();
    int count = loaded(player, System.currentTimeMillis());
    if (volley == null || count <= 0 || !volley.target().isValid()
        || !volley.target().world().uid().equals(player.world().uid())
        || volley.target().location().position().distance(player.location().position()) > getConfig().range) {
      return Outcome.MISSED;
    }
    List<ItemRef> bricks = bricks(player, count, use.adaptation().preferenceEnabled(player, LIGHTEST_FIRST));
    double multiplier = byLevel(getConfig().heftMultiplierByLevel, use.level());
    double budget = volley.target() instanceof PlayerRef ? getConfig().playerVolleyCap : Double.MAX_VALUE;
    int thrown = 0;
    for (ItemRef brick : bricks) {
      double damage = Math.min(Math.min(getConfig().maxDamagePerBrick, ArchitectBrickbat.heft(brick.type()) * multiplier), budget);
      if (damage <= 0D) {
        break;
      }
      if (thrown == 0) {
        if (!ArchitectBrickbat.launch(player, brick, volley.target(), damage, true)) {
          return Outcome.MISSED;
        }
      } else {
        LivingRef target = volley.target();
        AdaptApi.scheduler().runEntity(player, () -> ArchitectBrickbat.launch(player, brick, target, damage, true),
            (long) thrown * getConfig().spacingTicks);
      }
      budget -= damage;
      thrown++;
    }
    if (thrown == 0) {
      return Outcome.MISSED;
    }
    clear(player);
    addStat(player, "architect.counter-volley.bricks-thrown", thrown);
    Hand hand = BlockingShields.isShield(player.inventory().offHand()) ? Hand.OFF_HAND : Hand.MAIN_HAND;
    cue(FxAnchors.shield(player, hand), new FxCue(ArchitectDeclarations.Cues.COUNTER_VOLLEY,
            args(bricks.get(0).type(), thrown, true, hand == Hand.MAIN_HAND)), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.sound(Id.minecraft("entity.witch.throw"), 0.9F, 0.8F));
    return Outcome.QUIET;
  }

  /**
   * One item per brick, heaviest first (lightest with the preference): hotbar stacks only, never the held slot, never a
   * type held in either hand and never a type with a stack built from within the recent window.
   */
  List<ItemRef> bricks(PlayerRef player, int count, boolean lightestFirst) {
    PlayerInventoryRef inventory = player.inventory();
    int held = inventory.heldSlot();
    Set<Id> kept = new HashSet<>();
    kept.add(type(inventory.mainHand()));
    kept.add(type(inventory.offHand()));
    long now = AdaptApi.clock().millis();
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (slot == held || (item != null && !item.isEmpty() && now - placed.lastPlacedFrom(player, slot) < getConfig().recentStackMillis)) {
        kept.add(type(item));
      }
    }
    List<ItemRef> stacks = new ArrayList<>();
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (item != null && !item.isEmpty() && !kept.contains(item.type()) && ArchitectBrickbat.throwable(item)) {
        stacks.add(item);
      }
    }
    Comparator<ItemRef> byHeft = Comparator.comparingDouble((ItemRef item) -> ArchitectBrickbat.heft(item.type()));
    stacks.sort(lightestFirst ? byHeft : byHeft.reversed());
    List<ItemRef> bricks = new ArrayList<>(count);
    for (ItemRef stack : stacks) {
      for (int taken = 0; taken < stack.amount() && bricks.size() < count; taken++) {
        bricks.add(stack.copyWithAmount(1));
      }
    }
    return bricks;
  }

  private static @Nullable Id type(@Nullable ItemRef item) {
    return item == null || item.isEmpty() ? null : item.type();
  }

  private FxArgs args(Id block, int count, boolean fire, boolean mainHand) {
    return FxArgs.builder().id("block", block).integer("count", count).flag("fire", fire).flag("main", mainHand).build();
  }

  /** Small blocks circling the shield arm, one per loaded brick, for everyone nearby; the owner's HUD shows the count. */
  private void show(PlayerRef player, int count, int most) {
    HudStatus.charges(player.uuid(), this, count, most);
    List<ItemRef> next = bricks(player, 1, false);
    Id block = next.isEmpty() ? Id.minecraft("cobblestone") : next.get(0).type();
    boolean mainHand = !BlockingShields.isShield(player.inventory().offHand());
    FxArgs args = args(block, count, false, mainHand);
    FxAttach running = shown.get(player.uuid());
    if (running != null && running.active()) {
      running.update(args);
      return;
    }
    FxAttach attach = Fx.attach(this, player, new FxCue(ArchitectDeclarations.Cues.COUNTER_VOLLEY, args), FxKind.AESTHETIC, player);
    if (attach.active()) {
      shown.put(player.uuid(), attach);
      return;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(block);
    if (state != null) {
      fx(FxAnchors.shield(player, mainHand ? Hand.MAIN_HAND : Hand.OFF_HAND), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .burst(Particles.blockCrack(state), 3, 0.15D);
    }
  }

  private void clear(PlayerRef player) {
    loads.remove(player.uuid());
    HudStatus.charges(player.uuid(), this, 0, 0);
    FxAttach attach = shown.remove(player.uuid());
    if (attach != null) {
      attach.end();
    }
  }

  @ConfigDescription("Blocked hits load bricks from your hotbar; a perfect guard or a block at full load throws them all back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most bricks loaded at levels 1, 2 and 3.", impact = "Higher values make bigger volleys.")
    int[] maxLoadByLevel = {3, 4, 5};
    @ConfigDoc(value = "Brick damage per point of Brickbat heft at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] heftMultiplierByLevel = {1.2D, 1.4D, 1.6D};
    @ConfigDoc(value = "Most damage one brick deals.", impact = "Higher values let heavy blocks hit harder.")
    double maxDamagePerBrick = 12D;
    @ConfigDoc(value = "Most damage a whole volley deals a player.", impact = "Higher values favour the guard in duels.")
    double playerVolleyCap = 8D;
    @ConfigDoc(value = "Farthest attacker a volley reaches, in blocks.", impact = "Higher values answer archers farther away.")
    double range = 24D;
    @ConfigDoc(value = "How long a load lasts without another block, in milliseconds.", impact = "Higher values keep bricks loaded longer.")
    long loadDecayMillis = 6_000L;
    @ConfigDoc(value = "A hotbar stack built from within this many milliseconds is never thrown.", impact = "Higher values guard your building stack longer.")
    long recentStackMillis = 10_000L;
    @ConfigDoc(value = "Ticks between the bricks of one volley.", impact = "Lower values bunch the volley together.")
    int spacingTicks = 2;
  }
}
