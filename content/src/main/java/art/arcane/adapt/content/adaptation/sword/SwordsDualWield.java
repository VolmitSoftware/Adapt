/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SwordsDualWield extends SimpleAdaptation<SwordsDualWield.Config> {
  public static final Id ID = Id.adapt("sword/dual_wield");
  private static final Rgb GOLD = Rgb.of(0xFFD54A);
  private final Cooldowns fxThrottle = cooldowns();
  private final Map<UUID, Integer> hits = new ConcurrentHashMap<>();

  public SwordsDualWield() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("golden_sword"));
    setInterval(1800);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_swords_dual_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_sword"))
            .key("challenge_swords_dual_25k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_swords_dual_1k", "swords.dual-wield.bonus-damage", 1000, 400);
    registerMilestone("challenge_swords_dual_25k", "swords.dual-wield.bonus-damage", 25000, 1500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getSameMultiplier(level) - 1D, 0), 1);
    statLore(v, Format.pc(getMixedMultiplier(level) - 1D, 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }

    PlayerRef p = combat.attacker();
    ItemRef main = combat.mainHand();
    ItemRef off = p.inventory().offHand();
    if (!ItemKinds.isSword(off)) {
      return;
    }

    boolean sameWeapon = main.type().equals(off.type());
    double multiplier = sameWeapon ? getSameMultiplier(combat.level()) : getMixedMultiplier(combat.level());
    if (BindingPort.current().available() && !offHandTurn(p, e)) {
      return;
    }
    double originalDamage = e.damage();
    double heirloom = masterworked(p) ? SwordsHeirloomEdge.bankedBonus(off) : 0D;
    e.setDamage(scaledDamage(originalDamage, multiplier) + heirloom);
    double bonusDamage = e.damage() - originalDamage;
    xp(p, CombatXp.effectiveDamage(e.damage(), combat.target().health()) * getConfig().xpPerDamage);
    addStat(p, "swords.dual-wield.bonus-damage", bonusDamage);

    if (fxThrottle.isReady(p.uuid(), 250L)) {
      fxThrottle.mark(p.uuid());
      Loc center = p.location().add(0, 1, 0);
      cue(center, new FxCue(SwordsDeclarations.CUE_DUAL_WIELD, FxArgs.builder().vector("direction", p.location().direction())
          .flag("same", sameWeapon).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, p, (FxEmitter emitter) -> {
        FxEmitter twin = emitter.particle(Particles.CRIT, 6, 0, 0, 0, 0.25D, 0.05D);
        if (sameWeapon) {
          twin.dustBurst(GOLD, 2, 0.25D, 0.9F)
              .particle(Particles.WAX_ON, 1, 0, 0, 0, 0.05D, 0)
              .chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.35F, 1.5F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.25F, 1.6F);
        } else {
          twin.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.35F, 1.2F);
        }
      });
    }
  }

  @Override
  public void unregister() {
    hits.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hits.remove(e.player().uuid());
  }

  /**
   * Where the client is modded, swings alternate hands: every second swing that lands is the off hand's, which swings
   * and carries the bonus. A sweep shares its swing's turn; ability damage never takes a turn.
   */
  private boolean offHandTurn(PlayerRef p, EntityDamageByEntityEvent e) {
    if (AbilityDamage.dealing() || AbilityDamage.fixed(e)) {
      return false;
    }
    if (e.cause() == DamageCause.ENTITY_SWEEP_ATTACK) {
      return hits.getOrDefault(p.uuid(), 1) == 0;
    }
    if (e.cause() != DamageCause.ENTITY_ATTACK) {
      return false;
    }
    boolean off = hits.merge(p.uuid(), 1, (Integer a, Integer b) -> (a + b) & 1) == 0;
    if (off) {
      p.swingHand(Hand.OFF_HAND);
    }
    return off;
  }

  private double getSameMultiplier(int level) {
    return getConfig().sameWeaponBase + (getLevelPercent(level) * getConfig().sameWeaponFactor);
  }

  private double getMixedMultiplier(int level) {
    return getConfig().mixedWeaponBase + (getLevelPercent(level) * getConfig().mixedWeaponFactor);
  }

  static double scaledDamage(double originalDamage, double multiplier) {
    if (!Double.isFinite(originalDamage) || !Double.isFinite(multiplier)) {
      return 0D;
    }
    return Math.max(0D, originalDamage) * Math.max(1D, multiplier);
  }


  @ConfigDescription("Wield a sword in both hands for increased damage output.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Same Weapon Base for the Swords Dual Wield adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double sameWeaponBase = 1.12;
    @ConfigDoc(value = "Controls Same Weapon Factor for the Swords Dual Wield adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double sameWeaponFactor = 0.43;
    @ConfigDoc(value = "Controls Mixed Weapon Base for the Swords Dual Wield adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double mixedWeaponBase = 1.06;
    @ConfigDoc(value = "Controls Mixed Weapon Factor for the Swords Dual Wield adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double mixedWeaponFactor = 0.28;
    @ConfigDoc(value = "Controls Xp Per Damage for the Swords Dual Wield adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerDamage = 2.0;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
