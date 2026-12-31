package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingHaste;
import art.arcane.adapt.content.adaptation.brewing.upgraded.Apothecary;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pickaxes leading Brewing, first ability: Haste from a potion you brewed and drank counts one or two levels higher
 * while a pickaxe is in hand, and each natural block you mine gives drunk Haste, Night Vision and Fire Resistance back
 * a little time, never past the length they were brewed with.
 */
public final class RushTonic extends PairAbility<RushTonic.Config> {
  private static final Id HASTE = Id.minecraft("haste");
  private static final String SLOT = "rush-tonic";
  private final DigSpeed speed = new DigSpeed(this, SLOT, playerState());
  private final Map<UUID, Integer> refills = playerState();

  public RushTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_pickaxe"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + byLevel(getConfig().extraLevelsByLevel, level), 1);
    statLore(v, Format.duration(Math.round(byLevel(getConfig().refillSecondsByLevel, level) * 1000D), 2), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && ItemKinds.isPickaxe(player.inventory().mainHand()) && getActiveLevel(player) > 0) {
      fire(player, null, e.block().center(), false, e);
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && PickaxeSignals.ownNaturalBreak(e)) {
      fire(player, null, e.block().center(), false, e);
    }
  }

  /** Taking the pickaxe out of hand leaves the bonus for the grace window from now, then it ends. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef next = player.inventory().item(e.newSlot());
    if (ItemKinds.isPickaxe(next) || speed.active(player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!brewsHaste(player)) {
      return Outcome.MISSED;
    }
    boolean boosted = boost(player, use.level());
    if (context(BlockBreakEvent.class) == null) {
      return boosted ? Outcome.QUIET : Outcome.MISSED;
    }
    List<Id> topped = refill(player, use.level());
    if (topped.isEmpty()) {
      return boosted ? Outcome.QUIET : Outcome.MISSED;
    }
    int count = refills.merge(player.uuid(), 1, Integer::sum);
    if ((count - 1) % Math.max(1, getConfig().cueEveryBlocks) == 0) {
      show(player, topped);
    }
    return Outcome.QUIET;
  }

  /** Bottled Haste or Apothecary brews the Haste this reads; either one works. */
  private static boolean brewsHaste(PlayerRef player) {
    return works(BrewingHaste.ID, player) || works(Apothecary.ID, player);
  }

  /**
   * Applies the extra Haste levels as break speed for the grace window or the rest of the Haste, whichever is shorter;
   * false when no drunk Haste of the player's own brewing runs.
   */
  private boolean boost(PlayerRef player, int level) {
    EffectInstance haste = drunk(player, HASTE);
    if (haste == null) {
      speed.end(player);
      return false;
    }
    int ticks = haste.isInfinite() ? getConfig().graceTicks : Math.min(getConfig().graceTicks, haste.durationTicks());
    speed.apply(player, bonus(haste.amplifier(), byLevel(getConfig().extraLevelsByLevel, level), getConfig().hasteStepPerLevel),
        Math.max(1, ticks));
    return true;
  }

  /**
   * The break speed share that turns Haste of {@code amplifier} into Haste {@code extra} levels higher: Haste
   * multiplies dig speed by one plus {@code step} per level.
   */
  static double bonus(int amplifier, int extra, double step) {
    double base = 1D + step * (amplifier + 1);
    return (base + step * extra) / base - 1D;
  }

  /** Adds the per-block time to each sustained drunk effect, up to its brewed length; the types that gained time. */
  private List<Id> refill(PlayerRef player, int level) {
    int add = (int) Math.round(byLevel(getConfig().refillSecondsByLevel, level) * 20D);
    List<Id> topped = new ArrayList<>(3);
    for (String name : getConfig().sustainedEffects) {
      Id type = Id.parse(name);
      EffectInstance running = drunk(player, type);
      EffectInstance brewed = Brews.ownBrew(player, type);
      if (running == null || brewed == null || running.isInfinite()) {
        continue;
      }
      int next = Math.min(brewed.durationTicks(), running.durationTicks() + add);
      if (next <= running.durationTicks()) {
        continue;
      }
      player.addEffect(EffectInstance.of(type, next, running.amplifier()).withParticles(running.particles())
          .withIcon(running.icon()));
      Brews.holdBrew(player, type, next);
      topped.add(type);
    }
    return topped;
  }

  /** The running effect of {@code type} when it came from a potion the player brewed and drank, not a beacon's. */
  private static @Nullable EffectInstance drunk(PlayerRef player, Id type) {
    EffectInstance running = player.effect(type);
    if (running == null || running.ambient() || Brews.ownBrew(player, type) == null) {
      return null;
    }
    return running;
  }

  /** A faint swirl of the refilled brew's colour round the pickaxe head and a very low brew bubble. */
  private void show(PlayerRef player, List<Id> topped) {
    Rgb color = BrewFx.color(topped.getFirst());
    Loc head = FxAnchors.hand(player, Hand.MAIN_HAND);
    Vec3 grip = FxAnchors.handOffset(player, Hand.MAIN_HAND);
    cue(head, new FxCue(PickaxesDeclarations.CUE_RUSH_TONIC, FxArgs.builder().color("potion", color)
            .integer("count", topped.size()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.dust(color, 0.5F), 3, grip.x(), grip.y() + 0.2D, grip.z(), 0.12D, 0.01D)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, getConfig().brewVolume, 1.4F));
  }

  @ConfigDescription("Drunk Haste runs higher while you hold a pickaxe, and mining natural blocks tops up drunk Haste, Night Vision and Fire Resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Haste levels added while a pickaxe is in hand at levels 1, 2 and 3.", impact = "Higher values mine faster on the same potion.")
    int[] extraLevelsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Seconds given back to each sustained effect per natural block at levels 1, 2 and 3.", impact = "Higher values keep potions running longer while mining.")
    double[] refillSecondsByLevel = {0.5D, 0.75D, 1.0D};
    @ConfigDoc(value = "Drunk effects a mined block tops up, never past their brewed length.", impact = "Adding an effect here lets mining sustain it too.")
    String[] sustainedEffects = {"minecraft:haste", "minecraft:night_vision", "minecraft:fire_resistance"};
    @ConfigDoc(value = "Ticks the extra Haste lasts after the last dig or after the pickaxe leaves the hand.", impact = "Higher values keep the bonus on other tools longer.")
    int graceTicks = 200;
    @ConfigDoc(value = "Dig speed share vanilla Haste gives per level.", impact = "Match the server's Haste rule.")
    double hasteStepPerLevel = 0.2D;
    @ConfigDoc(value = "Refilling blocks between swirls on the pickaxe.", impact = "Lower values show the swirl more often.")
    int cueEveryBlocks = 4;
    @ConfigDoc(value = "Volume of the brew bubble when time comes back.", impact = "Higher values make each refill louder.")
    float brewVolume = 0.15F;
  }
}
