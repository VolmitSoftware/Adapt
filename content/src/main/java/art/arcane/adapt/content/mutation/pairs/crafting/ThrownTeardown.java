package art.arcane.adapt.content.mutation.pairs.crafting;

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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;

/** Crafting leading Axes, third ability: a Throwing Axe that lands among drops takes them apart where they lie. */
public final class ThrownTeardown extends PairAbility<ThrownTeardown.Config> {
  private static final Id SNOWBALL = Id.minecraft("snowball");

  public ThrownTeardown(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().itemsByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef axe = e.projectile();
    if (!SNOWBALL.equals(axe.type()) || !HewnSalvage.isAxe(axe.item().type())
        || !(axe.shooter() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, axe.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc at = use.center();
    double reach = getConfig().reach;
    List<EntityRef> near = at.world().entitiesIn(Box.around(at.position(), reach, reach, reach),
        (EntityRef entity) -> entity instanceof ItemEntityRef item && item.isValid());
    int limit = byLevel(getConfig().itemsByLevel, use.level());
    double share = byLevel(getConfig().shareByLevel, use.level());
    int taken = 0;
    for (EntityRef entity : near) {
      if (taken >= limit) {
        break;
      }
      ItemEntityRef drop = (ItemEntityRef) entity;
      if (!canSnatchItem(player, drop) || Salvage.check(player, drop) != Salvage.Check.GO) {
        continue;
      }
      ItemRef source = drop.item().copy();
      List<ItemRef> materials = Salvage.materials(source, share);
      if (materials.isEmpty()) {
        continue;
      }
      Salvage.replace(drop, materials);
      cue(drop.location(), CraftingDeconstruction.deconstructCue(source, false, false, null), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
          .particle(Particles.itemCrack(source), 12, 0, 0, 0, 0.15D, 0.15D));
      taken++;
    }
    if (taken == 0) {
      return Outcome.MISSED;
    }
    fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ITEM_AXE_STRIP, 0.9F, 0.8F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Throwing Axe that lands among dropped items takes them apart where they lie.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Dropped stacks one throw takes apart at levels 1, 2 and 3.", impact = "Higher values salvage more per throw.")
    int[] itemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the ingredients given back at levels 1, 2 and 3.", impact = "Higher values return more materials; 1 returns every ingredient.")
    double[] shareByLevel = {0.5D, 0.5D, 0.75D};
    @ConfigDoc(value = "Blocks from the landing spot searched for dropped items.", impact = "Higher values reach drops farther from where the axe lands.")
    double reach = 1.5D;
  }
}
