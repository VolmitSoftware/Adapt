package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Swords, third ability: sneak-right-click a grindstone with a bone to sharpen your pets' bites for ten
 * minutes, paid in levels, as Whetstone Ritual sharpens a sword.
 */
public final class WhettedFangs extends PairAbility<WhettedFangs.Config> {
  private static final Id GRINDSTONE = Id.minecraft("grindstone");
  private static final Id BONE = Id.minecraft("bone");
  private static final Id MODIFIER = Id.adapt("signature-whetted-fangs");
  private final Map<UUID, Long> sharpUntil = new ConcurrentHashMap<>();

  public WhettedFangs(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("grindstone"));
    requires(SwordsWhetstoneRitual.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().levelCostByLevel, level), 2);
  }

  @Override
  public void unregister() {
    sharpUntil.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || e.clickedBlock() == null || !GRINDSTONE.equals(e.clickedBlock().type())
        || !BONE.equals(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0
        || PetEvents.level(SwordsWhetstoneRitual.ID, player) <= 0) {
      return;
    }
    int cost = byLevel(getConfig().levelCostByLevel, getActiveLevel(player));
    if (TamePets.near(player, getConfig().radius).isEmpty()) {
      HudStatus.show(player, Text.key(PairMessages.signatureKey(getSlot()) + ".no_pet").resolve(player));
      return;
    }
    if (player.level() < cost) {
      HudStatus.show(player, Text.key(PairMessages.signatureKey(getSlot()) + ".levels").with("levels", cost).resolve(player));
      return;
    }
    fire(player, null, e.clickedBlock().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    int cost = byLevel(getConfig().levelCostByLevel, use.level());
    List<LivingRef> pets = TamePets.near(player, getConfig().radius);
    if (e == null || pets.isEmpty() || player.level() < cost) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    player.setLevel(player.level() - cost);
    double damage = byLevel(getConfig().damageByLevel, use.level());
    for (LivingRef pet : pets) {
      AdaptApi.scheduler().runEntity(pet, () -> sharpen(pet, damage));
      GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_FANG).forTicks((int) getConfig().sharpTicks));
    }
    GuardFx.cue(this, player.location().add(0, 1, 0), TamingDeclarations.CUE_SHARPEN, FxArgs.EMPTY, FxPriority.GAMEPLAY, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 12, 0.5D));
    return Outcome.INSTANT;
  }

  private void sharpen(LivingRef pet, double damage) {
    if (!pet.hasAttribute(Attributes.ATTACK_DAMAGE)) {
      return;
    }
    long until = System.currentTimeMillis() + (getConfig().sharpTicks * 50L);
    sharpUntil.put(pet.uuid(), until);
    pet.setTransientModifier(Attributes.ATTACK_DAMAGE, new AttributeMod(MODIFIER, damage, AttributeOperation.ADD_VALUE));
    AdaptApi.scheduler().runEntity(pet, () -> dull(pet, until), getConfig().sharpTicks);
  }

  private void dull(LivingRef pet, long until) {
    if (sharpUntil.remove(pet.uuid(), until)) {
      pet.removeModifier(Attributes.ATTACK_DAMAGE, MODIFIER);
    }
  }

  @ConfigDescription("Sneak-click a grindstone with a bone to sharpen your pets' bites for levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bite damage added at levels 1, 2 and 3.", impact = "Higher values make sharpened pets hit harder.")
    double[] damageByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Experience levels the sharpening costs at levels 1, 2 and 3.", impact = "Higher values make it cost more.")
    int[] levelCostByLevel = {3, 4, 5};
    @ConfigDoc(value = "How long the sharpening lasts, in ticks.", impact = "Higher values keep pets sharp longer.")
    long sharpTicks = 12_000L;
    @ConfigDoc(value = "Radius around you in which pets are sharpened, in blocks.", impact = "Higher values sharpen farther pets.")
    double radius = 24D;
  }
}
