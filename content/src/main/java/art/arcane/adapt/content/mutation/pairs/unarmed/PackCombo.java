package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Taming, first ability: your Combo Chain stacks lift your nearby pets' damage, and from level 2 a
 * full five stacks send them all at your target.
 */
public final class PackCombo extends PairAbility<PackCombo.Config> {
  private static final Rgb PACK_TINT = new Rgb(214, 160, 82);
  private final Map<UUID, Long> windows = new ConcurrentHashMap<>();

  public PackCombo(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perStackByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player) || UnarmedKit.stacks(player) <= 0) {
      return;
    }
    int level = getActiveLevel(player);
    Long until = windows.get(player.uuid());
    boolean open = until != null && System.currentTimeMillis() < until;
    if (!open || (level >= getConfig().pounceLevel && UnarmedKit.stacks(player) >= getConfig().pounceStacks)) {
      fire(player, victim, victim.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void bite(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager();
    UUID owner = damager == null ? null : damager.tameOwner();
    PlayerRef player = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (e.isCancelled() || player == null || getActiveLevel(player) <= 0) {
      return;
    }
    Long until = windows.get(player.uuid());
    int stacks = UnarmedKit.stacks(player);
    if (until != null && System.currentTimeMillis() < until && stacks > 0) {
      e.setDamage(e.damage() * (1D + (stacks * byLevel(getConfig().perStackByLevel, getActiveLevel(player)))));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<LivingRef> pets = UnarmedKit.pets(player, player.location(), getConfig().petRadius, UnarmedKit.MAX_CREATURES);
    if (pets.isEmpty()) {
      return Outcome.MISSED;
    }
    LivingRef target = use.target();
    if (target != null && use.level() >= getConfig().pounceLevel && UnarmedKit.stacks(player) >= getConfig().pounceStacks) {
      for (LivingRef pet : pets) {
        if (pet instanceof MobRef mob) {
          mob.setTarget(target);
        }
      }
    }
    windows.put(player.uuid(), System.currentTimeMillis() + (getConfig().windowTicks * 50L));
    int stacks = Math.max(1, UnarmedKit.stacks(player));
    for (LivingRef pet : pets) {
      MarkPort.current().line("unarmed/pack_combo", pet.uuid().toString(), player, player.location().add(0D, 1D, 0D),
          pet.location().add(0D, pet.height() / 2D, 0D),
          new MarkStyle(PACK_TINT, 1.0F, Math.min(6.0F, 1.0F + stacks), false, false), getConfig().windowTicks);
    }
    if (target != null && use.level() >= getConfig().pounceLevel && UnarmedKit.stacks(player) >= getConfig().pounceStacks) {
      UnarmedFx.outline("unarmed/pack_combo", player, target, PACK_TINT, 30);
      UnarmedFx.cue(this, target, UnarmedDeclarations.cue("pack_tether"), FxArgs.builder().flag("pounce", true).build(),
          player, (FxEmitter fx) -> {
          });
    }
    return Outcome.lasting(player, getConfig().windowTicks);
  }

  @ConfigDescription("Combo Chain stacks lift your nearby pets' damage; from level 2 five stacks send them at your target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pet damage added per combo stack at levels 1, 2 and 3.", impact = "Higher values make the pack hit harder.")
    double[] perStackByLevel = {0.04D, 0.06D, 0.1D};
    @ConfigDoc(value = "Blocks around you pets must be to share the combo.", impact = "Higher values reach pets farther away.")
    double petRadius = 8D;
    @ConfigDoc(value = "Level from which a full combo sends the pets at your target.", impact = "Lower values unlock the pounce sooner.")
    int pounceLevel = 2;
    @ConfigDoc(value = "Combo stacks that send the pets at your target.", impact = "Lower values pounce sooner in a chain.")
    int pounceStacks = 5;
    @ConfigDoc(value = "Ticks one firing keeps the pet bonus working before it fires again.", impact = "Higher values play the cue less often.")
    int windowTicks = 100;
  }
}
