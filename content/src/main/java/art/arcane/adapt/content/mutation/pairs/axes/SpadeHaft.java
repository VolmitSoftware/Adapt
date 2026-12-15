package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeDropCatch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/**
 * Axes leading Excavation, third ability: your axe digs dirt, grass and podzol as a shovel of its tier would, and what
 * it digs goes into your inventory. The speed comes as Haste while the swing lasts.
 */
public final class SpadeHaft extends PairAbility<SpadeHaft.Config> {
  private static final Id HASTE = Id.minecraft("haste");
  private static final Set<String> SOIL = Set.of("dirt", "grass_block", "podzol", "coarse_dirt", "rooted_dirt",
      "mycelium", "dirt_path", "farmland", "mud");

  public SpadeHaft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shovelSpeedByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (!isSoil(e.block().type()) || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), false);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (player != null && isSoil(e.brokenState().type()) && ItemKinds.isAxe(player.inventory().mainHand())
        && getActiveLevel(player) > 0 && !Mutations.farmed(e.block())) {
      AxeDropCatch.transfer(e, player, (Id type) -> true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double speed = shovelSpeed(player.inventory().mainHand().type()) * byLevel(getConfig().shovelSpeedByLevel, use.level());
    int amplifier = (int) Math.max(0L, Math.min(getConfig().maxHaste, Math.round((speed - 1D) / 0.2D) - 1L));
    player.addEffect(EffectInstance.of(HASTE, getConfig().hasteTicks, amplifier).withParticles(false).withIcon(false));
    if (use.at() != null) {
      Loc centre = use.at().add(0.5D, 0.5D, 0.5D);
      Vec3 towardMiner = player.eyeLocation().position().subtract(centre.position()).normalize();
      fx(centre.add(towardMiner.multiply(0.9D)), FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(player)
          .burst(Particles.dustTransition(Rgb.of(0xA57047), Rgb.of(0xE4B379), 0.7F), 4, 0.12D);
    }
    return Outcome.MISSED;
  }

  /** The dig speed of the shovel of the same tier as {@code axe}. */
  static double shovelSpeed(Id axe) {
    return switch (axe.isMinecraft() ? axe.path() : "") {
      case "wooden_axe" -> 2D;
      case "stone_axe" -> 4D;
      case "iron_axe" -> 6D;
      case "diamond_axe" -> 8D;
      case "netherite_axe" -> 9D;
      case "golden_axe" -> 12D;
      default -> 6D;
    };
  }

  static boolean isSoil(Id type) {
    return type.isMinecraft() && SOIL.contains(type.path());
  }

  @ConfigDescription("Your axe digs dirt, grass and podzol at a share of a shovel's speed, into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the matching shovel's speed at levels 1, 2 and 3.", impact = "Higher values dig soil faster.")
    double[] shovelSpeedByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks the Haste lasts after each dig starts.", impact = "Higher values keep the speed between blocks.")
    int hasteTicks = 20;
    @ConfigDoc(value = "Highest Haste amplifier the speed may reach.", impact = "Lower values cap very fast digging.")
    int maxHaste = 50;
  }
}
