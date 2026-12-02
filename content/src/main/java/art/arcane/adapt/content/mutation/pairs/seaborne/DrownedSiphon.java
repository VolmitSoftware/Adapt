package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Enchanting, second ability: a drowned you kill with a trident can give up its trident. */
public final class DrownedSiphon extends PairAbility<DrownedSiphon.Config> {
  private static final Id DROWNED = Id.minecraft("drowned");

  public DrownedSiphon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef drowned = e.entity();
    PlayerRef player = e.killer();
    if (player == null || !DROWNED.equals(drowned.type()) || getActiveLevel(player) <= 0 || !byTrident(e, player)
        || !SeaborneKit.TRIDENT.equals(drowned.equipment(EquipmentSlot.MAIN_HAND).type())) {
      return;
    }
    fire(player, drowned, drowned.location(), Mutations.farmed(player, drowned), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    LivingRef drowned = e.entity();
    ItemRef held = drowned.equipment(EquipmentSlot.MAIN_HAND);
    e.drops().removeIf((ItemRef drop) -> SeaborneKit.TRIDENT.equals(drop.type()));
    ItemRef trident = held.copyWithAmount(1);
    if (trident.maxDamage() > 0) {
      trident.setDamage(Math.min(trident.damage(), trident.maxDamage() / 2));
    }
    e.drops().add(trident);
    cue(drowned.location().add(0D, 1D, 0D),
        new FxCue(SeaborneDeclarations.Cues.TRIDENT_WRENCH,
        FxArgs.builder().entity("target", use.player().uuid()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.ENCHANT, 16, 0D, 0D, 0D, 0.5D, 0.4D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.6F, 1.3F));
    return Outcome.INSTANT;
  }

  private static boolean byTrident(EntityDeathEvent e, PlayerRef player) {
    return SeaborneKit.thrower(e.directDamager()) == player
        || (e.directDamager() == player && SeaborneKit.TRIDENT.equals(player.inventory().mainHand().type()));
  }

  @ConfigDescription("A drowned you kill with a trident can drop its own trident, enchantments and all.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance the drowned drops its trident at levels 1, 2 and 3.", impact = "Higher values give tridents more often.")
    double[] chanceByLevel = {0.15D, 0.25D, 0.35D};
  }
}
