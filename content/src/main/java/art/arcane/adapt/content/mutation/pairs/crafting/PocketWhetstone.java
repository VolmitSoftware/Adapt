package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Crafting leading Swords, second ability: sneak right-click with a sword and a carried grindstone to run
 * Whetstone Ritual without setting the grindstone down.
 */
public final class PocketWhetstone extends PairAbility<PocketWhetstone.Config> {
  private static final Id GRINDSTONE = Id.minecraft("grindstone");

  public PocketWhetstone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
    requires(SwordsWhetstoneRitual.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND || !e.startsItemUse() || e.isUseDenied()) {
      return;
    }
    if (hone(e.player())) {
      e.setCancelled(true);
    }
  }

  private boolean hone(PlayerRef player) {
    if (!player.isSneaking() || !player.inventory().mainHand().type().path().endsWith("_sword")
        || getActiveLevel(player) <= 0 || !(GRINDSTONE.equals(player.inventory().offHand().type())
        || player.inventory().offHand().isEmpty() && player.inventory().contains(GRINDSTONE, 1))) {
      return false;
    }
    return fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    SwordsWhetstoneRitual ritual = PairAbility.owned(SwordsWhetstoneRitual.ID, SwordsWhetstoneRitual.class);
    int level = ritual == null ? 0 : Parents.level(player, SwordsWhetstoneRitual.ID);
    if (level <= 0) {
      return Outcome.MISSED;
    }
    int ticks = ritual.getBuffDurationTicks(level);
    double damage = SwordsWhetstoneRitual.sharpnessDamage(ritual.getBuffStrength(level))
        * byLevel(getConfig().shareByLevel, use.level());
    ritual.sharpen(player, damage, ticks);
    FidelityKit.layer(player, SwordsDeclarations.LAYER_GRINDSTONE, null, 0, 20);
    SwordsWhetstoneRitual.glint(player, ticks, 0);
    cue(player.location().add(0, 1, 0), new FxCue(CraftingPairCues.POCKET_WHETSTONE, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 8, 0, 0.3D, 0, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.8F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sharpen a sword anywhere with a carried grindstone. At top rank the portable ritual gives a quarter more sharpness damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the ritual's sharpness a portable grindstone gives at levels 1, 2 and 3.", impact = "Higher values increase the portable bonus.")
    double[] shareByLevel = {0.8D, 1D, 1.25D};

    public Config() {
      cooldownMillisByLevel = new long[]{35_000L, 25_000L, 15_000L};
    }
  }
}
