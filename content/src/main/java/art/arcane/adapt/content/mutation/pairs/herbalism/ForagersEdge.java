package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

/**
 * Herbalism leading Hunter, first ability: food from crops you harvested yourself grants Strength and Speed when you
 * eat it. Each harvest adds its produce to a per-player tally that eating spends.
 */
public final class ForagersEdge extends PairAbility<ForagersEdge.Config> {
  private final HerbalismG1Parts.Tally tally = new HerbalismG1Parts.Tally();
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SPEED = Id.minecraft("speed");

  public ForagersEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carrot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().buffMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    BlockStateRef broken = e.brokenState();
    if (player == null || getActiveLevel(player) <= 0 || broken.age() < 0 || broken.age() != broken.maxAge()) {
      return;
    }
    for (ItemEntityRef item : e.items()) {
      ItemRef stack = item.item();
      if (HerbalismHungryHippo.isFood(stack.type()) && HerbalismDeclarations.HOMEGROWN.write(stack, player.uuid())) {
        item.setItem(stack);
      } else {
        bank(player, stack);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef crop = Declarations.registered() ? null : HerbalismParts.replantTarget(e);
    if (crop == null) {
      return;
    }
    Id seed = crop.state().placementItem();
    boolean seedKept = false;
    for (ItemRef drop : crop.drops(player.inventory().mainHand(), player)) {
      if (!seedKept && drop.type().equals(seed) && drop.amount() > 0) {
        drop.setAmount(drop.amount() - 1);
        seedKept = true;
      }
      bank(player, drop);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    Id food = e.item().type();
    if (getActiveLevel(player) <= 0 || !HerbalismHungryHippo.isFood(food)) {
      return;
    }
    if (Declarations.registered()
        ? !HerbalismDeclarations.HOMEGROWN.read(e.item()).map(player.uuid()::equals).orElse(false)
        : tally.of(player, food) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (!Declarations.registered()) {
      tally.add(player, e.item().type(), -1);
    }
    int ticks = (int) (byLevel(getConfig().buffMillisByLevel, use.level()) / 50L);
    player.addEffect(EffectInstance.of(STRENGTH, ticks, getConfig().strengthAmplifier));
    player.addEffect(EffectInstance.of(SPEED, ticks, getConfig().speedAmplifier));
    cue(player.location().add(0D, 1D, 0D), new FxCue(Id.adapt("herbalism/forager_rush"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .burst(Particles.HAPPY_VILLAGER, 8, 0.4D));
    return Outcome.lasting(player, ticks);
  }

  private void bank(PlayerRef player, ItemRef item) {
    if (ItemKinds.isItem(item) && item.amount() > 0 && HerbalismHungryHippo.isFood(item.type())) {
      tally.add(player, item.type(), item.amount());
    }
  }

  @ConfigDescription("Food you harvested yourself grants Strength and Speed when you eat it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long Strength and Speed last at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the boost longer.")
    long[] buffMillisByLevel = {5_000L, 10_000L, 15_000L};
    @ConfigDoc(value = "Strength amplifier, 0 for Strength I.", impact = "Higher values hit harder.")
    int strengthAmplifier = 0;
    @ConfigDoc(value = "Speed amplifier, 0 for Speed I.", impact = "Higher values run faster.")
    int speedAmplifier = 0;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 60_000L, 60_000L};
    }
  }
}
