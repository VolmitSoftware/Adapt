package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Stealth leading Crafting, first ability: an unseen hit can take apart the mob's held crossbow, axe or sword. A share
 * of its materials falls into your inventory, as Deconstruction would yield them, and the mob fights barehanded.
 */
public final class QuietDisassembly extends PairAbility<QuietDisassembly.Config> {
  public QuietDisassembly(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("loom"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().yieldByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || !(combat.target() instanceof MobRef mob)
        || !WeaponParts.weapon(mob.equipment(EquipmentSlot.MAIN_HAND).type())
        || !StealthKit.unseenBy(combat.attacker(), mob)) {
      return;
    }
    fire(combat.attacker(), mob, mob.location(), Mutations.farmed(combat.attacker(), mob));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mob = use.target();
    PlayerRef player = use.player();
    if (mob == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef weapon = mob.equipment(EquipmentSlot.MAIN_HAND);
    if (!WeaponParts.weapon(weapon.type()) || mob.equipmentDropChance(EquipmentSlot.MAIN_HAND) <= 0F) {
      return Outcome.MISSED;
    }
    mob.setEquipment(EquipmentSlot.MAIN_HAND, AdaptApi.platform().host().items().empty());
    for (ItemRef part : WeaponParts.share(weapon.type(), byLevel(getConfig().yieldByLevel, use.level()))) {
      UnarmedFx.flyIn(part, mob.eyeLocation(), player);
      for (ItemRef left : player.inventory().addItem(part)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    Loc grip = mob.location().add(0, 1, 0);
    cue(grip, new FxCue(StealthDeclarations.cue("disassemble"), StealthFx.toward(grip, player.eyeLocation()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An unseen hit can take apart a mob's weapon and give you part of its materials.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an unseen hit takes the weapon apart at levels 1, 2 and 3.", impact = "Higher values disarm more often.")
    double[] chanceByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "Share of the weapon's materials you get at levels 1, 2 and 3.", impact = "Higher values give more materials.")
    double[] yieldByLevel = {0.25D, 0.4D, 0.5D};
  }
}
