package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeclaredSpriteSizesTest {
    private static final float GLYPH_SIZE = 0.15F;

    @BeforeAll
    static void declare() {
        DeclarationLog.declare(new BuiltinAddon());
    }

    private static ParticleDefinition declared(Id id) {
        ParticleDefinition particle = DeclarationLog.particle(id);
        assertNotNull(particle, id.toString());
        return particle;
    }

    @Test
    void brewingFumeIsASmallPuffNotARisingBlob() {
        ParticleDefinition fume = declared(BrewingDeclarations.FUME);

        assertEquals(0.16F, fume.sizeEnd(), 1.0E-6F);
        assertTrue(fume.sizeStart() <= fume.sizeEnd(), "a fume grows as it rises, it never starts larger");
    }

    @Test
    void glyphSpritesStayAccentSized() {
        for (Id glyph : List.of(BlockingDeclarations.WARD_GLYPH, GolemancyDeclarations.RUNE_GLYPH.id(),
                GolemancyDeclarations.WARD_PLATE.id())) {
            ParticleDefinition particle = declared(glyph);
            assertTrue(particle.sizeStart() <= GLYPH_SIZE && particle.sizeEnd() <= GLYPH_SIZE, glyph.toString());
        }
    }

    @Test
    void everyDeclaredSpriteFitsTheClientCap() {
        for (ParticleDefinition particle : DeclarationLog.snapshot().particles().values()) {
            float cap = SpriteDefinitions.cap(particle.motion().name().toLowerCase(Locale.ROOT));
            assertTrue(particle.sizeStart() <= cap && particle.sizeEnd() <= cap, particle.id() + " is larger than " + cap);
        }
    }
}
