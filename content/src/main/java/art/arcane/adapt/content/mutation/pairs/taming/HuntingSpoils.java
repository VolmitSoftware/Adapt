package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingLeather;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Taming leading Crafting, second ability: animals your pets kill drop cooked meat and, now and then, leather. */
public final class HuntingSpoils extends PairAbility<HuntingSpoils.Config> {
  private static final Map<Id, Id> COOKED = Map.of(
      Id.minecraft("beef"), Id.minecraft("cooked_beef"),
      Id.minecraft("porkchop"), Id.minecraft("cooked_porkchop"),
      Id.minecraft("chicken"), Id.minecraft("cooked_chicken"),
      Id.minecraft("mutton"), Id.minecraft("cooked_mutton"),
      Id.minecraft("rabbit"), Id.minecraft("cooked_rabbit"),
      Id.minecraft("cod"), Id.minecraft("cooked_cod"),
      Id.minecraft("salmon"), Id.minecraft("cooked_salmon"));
  private static final Set<Id> HIDES = Set.of(Id.minecraft("cow"), Id.minecraft("mooshroom"), Id.minecraft("horse"),
      Id.minecraft("donkey"), Id.minecraft("mule"), Id.minecraft("llama"), Id.minecraft("trader_llama"),
      Id.minecraft("hoglin"), Id.minecraft("camel"));
  private static final Id LEATHER = Id.minecraft("leather");

  public HuntingSpoils(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
    requires(CraftingLeather.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cookedShareByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().leatherChanceByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    if (e.platformCancelled() || !e.entity().has(EntityTrait.ANIMAL)) {
      return;
    }
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || getActiveLevel(owner) <= 0 || PetEvents.level(CraftingLeather.ID, owner) <= 0) {
      return;
    }
    fire(owner, e.entity(), e.entity().location(), Mutations.farmed(owner, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    double cookShare = byLevel(getConfig().cookedShareByLevel, use.level());
    List<ItemRef> drops = e.drops();
    boolean changed = false;
    boolean cookedMeat = false;
    for (int i = 0; i < drops.size(); i++) {
      ItemRef drop = drops.get(i);
      Id cooked = drop == null ? null : COOKED.get(drop.type());
      if (cooked != null && random.nextDouble() < cookShare) {
        drops.set(i, AdaptApi.platform().host().items().create(cooked, drop.amount()));
        cookedMeat = true;
        changed = true;
      }
    }
    if (HIDES.contains(e.entity().type()) && random.nextDouble() < byLevel(getConfig().leatherChanceByLevel, use.level())) {
      drops.add(AdaptApi.platform().host().items().create(LEATHER, 1));
      changed = true;
    }
    if (!changed) {
      return Outcome.MISSED;
    }
    if (cookedMeat) {
      double ration = byLevel(getConfig().packHealByLevel, use.level());
      for (LivingRef hunter : TamePets.near(use.player(), getConfig().packRadius)) {
        if (hunter.isValid() && !hunter.isDead() && hunter.health() < hunter.maxHealth()) {
          hunter.heal(Math.min(hunter.maxHealth() - hunter.health(), ration));
        }
      }
    }
    GuardFx.cue(this, e.entity().location().add(0, 0.5D, 0), TamingDeclarations.CUE_COOK_SMOKE, FxArgs.builder().build(),
        FxPriority.COMBAT, use.player(), (FxEmitter fx) -> fx.burst(Particles.SMALL_FLAME, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Cooked kills feed your pack and hide animals can drop extra leather.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance each raw meat drop comes out cooked, at levels 1, 2 and 3.", impact = "Higher values cook more of the meat.")
    double[] cookedShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Chance a hide animal drops one extra leather, at levels 1, 2 and 3.", impact = "Higher values drop leather more often.")
    double[] leatherChanceByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Health each nearby pet regains per kill that cooks meat.", impact = "A larger ration mends more of the pack after a hunt.")
    double[] packHealByLevel = {2D, 4D, 8D};
    @ConfigDoc(value = "Range of a shared meal in blocks.", impact = "A larger radius reaches pets farther from the owner.")
    double packRadius = 16D;
  }
}
