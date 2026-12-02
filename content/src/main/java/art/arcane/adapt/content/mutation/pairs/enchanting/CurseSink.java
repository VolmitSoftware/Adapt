package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Enchanting leading Golemancy, third ability: clicking your golem with a cursed item moves the curses onto it; each
 * one makes the golem hit harder and take more damage.
 */
public final class CurseSink extends PairAbility<CurseSink.Config> {
  private static final DataKey<Integer> CURSES = DataKey.adapt("enchanting-golem-curses", DataCodecs.INT);

  public CurseSink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crying_obsidian"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().cursesByLevel, level), 1);
    statLore(v, Format.f(getConfig().attackPerCurse, 1), 2);
    statLore(v, Format.pc(getConfig().damageTakenPerCurse, 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || getActiveLevel(player) <= 0
        || !EnchantingCurseCleansing.hasStrippableCurse(player.inventory().mainHand()) || !GolemOwners.ownedBy(e.clicked(), player)) {
      return;
    }
    fire(player, null, e.clicked().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    EntityRef golem = e.clicked();
    PlayerRef player = use.player();
    ItemRef held = player.inventory().mainHand();
    int carried = golem.data().getOrDefault(CURSES, 0);
    int room = byLevel(getConfig().cursesByLevel, use.level()) - carried;
    if (room <= 0) {
      return Outcome.MISSED;
    }
    ItemRef cleaned = held.copy();
    List<Id> curses = new ArrayList<>();
    for (Id enchant : cleaned.enchantments().keySet()) {
      if (EnchantingCurseCleansing.isCurse(enchant)) {
        curses.add(enchant);
      }
    }
    for (Id enchant : cleaned.storedEnchantments().keySet()) {
      if (EnchantingCurseCleansing.isCurse(enchant)) {
        curses.add(enchant);
      }
    }
    int moved = Math.min(room, curses.size());
    for (int i = 0; i < moved; i++) {
      cleaned.removeEnchantment(curses.get(i));
      cleaned.removeStoredEnchantment(curses.get(i));
    }
    if (moved <= 0) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    player.inventory().setMainHand(cleaned);
    golem.data().set(CURSES, carried + moved);
    EnchantingCues.play(this, golem.location().add(0, 1D, 0), EnchantingDeclarations.CUE_CURSE_SINK, FxArgs.EMPTY, FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.SOUL, 12, 0, 0.6D, 0, 0.5D, 0.03D)
            .sound(Sounds.ENTITY_ELDER_GUARDIAN_CURSE, 0.4F, 1.4F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    int victimCurses = curses(e.entity());
    if (victimCurses > 0 && e.damage() > 0D) {
      e.setDamage(e.damage() * (1D + (victimCurses * getConfig().damageTakenPerCurse)));
    }
    if (e instanceof EntityDamageByEntityEvent hit) {
      int attackerCurses = curses(hit.damager());
      if (attackerCurses > 0) {
        e.setDamage(e.damage() + (attackerCurses * getConfig().attackPerCurse));
      }
    }
  }

  private static int curses(EntityRef golem) {
    int carried = golem.data().getOrDefault(CURSES, 0);
    return carried > 0 && GolemOwners.owner(golem) != null ? carried : 0;
  }

  @ConfigDescription("Clicking your golem with a cursed item moves the curses onto it, trading toughness for attack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Curses one golem can carry at levels 1, 2 and 3.", impact = "Higher values allow stronger, more fragile golems.")
    int[] cursesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Attack damage each carried curse adds.", impact = "Higher values make cursed golems hit harder.")
    double attackPerCurse = 2D;
    @ConfigDoc(value = "Extra share of damage a golem takes for each carried curse.", impact = "Higher values make cursed golems more fragile.")
    double damageTakenPerCurse = 0.1D;
  }
}
