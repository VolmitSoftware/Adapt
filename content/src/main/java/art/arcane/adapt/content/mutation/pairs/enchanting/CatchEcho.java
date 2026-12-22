package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/** Enchanting leading Seaborne, second ability: experience from fishing charges the enchanted book in your hand. */
public final class CatchEcho extends PairAbility<CatchEcho.Config> {
  private static final Id WATER = Id.minecraft("water");

  public CatchEcho(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (e.state() != PlayerFishEvent.State.CAUGHT_FISH || e.experience() <= 0 || getActiveLevel(player) <= 0
        || EnchantingPairKit.bookHand(player, true, true) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerFishEvent e = context(PlayerFishEvent.class);
    PlayerRef player = use.player();
    Hand hand = EnchantingPairKit.bookHand(player, true, true);
    if (e == null || hand == null) {
      return Outcome.MISSED;
    }
    int gain = (int) Math.round(e.experience() * getConfig().chargePerExperience * byLevel(getConfig().multiplierByLevel, use.level()));
    if (!EnchantingPairKit.charge(player, hand, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    Loc hook = e.hook() == null ? player.location() : e.hook().location();
    double surface = surface(hook);
    double down = surface - hook.y();
    EnchantingPairKit.feedBook(this, EnchantingDeclarations.CUE_CATCH_FEED, hook, player, hand, null, null, null,
        EnchantingCues.FEED_LIFT, (FxArgs.Builder args) -> args.number("surface", surface),
        EnchantingPairKit.feedFallback(hook, EnchantingPairKit.bookPoint(player, hand == Hand.MAIN_HAND
            ? player.inventory().heldSlot() : EnchantingPairKit.OFF_HAND_SLOT), (FxEmitter fx) -> fx
            .particle(Particles.BUBBLE_POP, 4, 0, down, 0, 0.25D, 0.02D)
            .particle(Particles.SPLASH, 2, 0, down, 0, 0.2D, 0.05D)));
    EnchantingPairKit.packMark(this, hook.add(0D, down, 0D), player, PackLook.FOAM_RING, SkillMaterial.SEABORNE_FOAM,
        new Vec3(0.9D, 0.9D, 0.9D), Quat.IDENTITY, 8);
    EnchantingPairKit.packFeed(this, hook, player, hand, EnchantingCues.FEED_LIFT);
    return Outcome.INSTANT;
  }

  /**
   * The height of the water's surface at {@code hook}: the top of its water block less the fluid's deficit, or the
   * hook's own height when it is not in water.
   */
  static double surface(Loc hook) {
    BlockRef block = hook.world() == null ? null : hook.world().blockAt(hook);
    if (block == null || !WATER.equals(block.type())) {
      return hook.y();
    }
    String raw = block.state().property("level");
    int level = raw == null ? 0 : Math.min(7, Integer.parseInt(raw));
    return block.y() + (8D - level) / 9D;
  }

  @ConfigDescription("Experience from fishing charges the enchanted book in your hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each point of fishing experience gives before the level multiplier; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 2D;
    @ConfigDoc(value = "Multiplier on fishing experience charge at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    double[] multiplierByLevel = {2D, 3D, 4D};
  }
}
