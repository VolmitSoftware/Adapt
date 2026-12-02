package art.arcane.adapt.client.fx;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpriteDefinitionsTest {
    private static final JsonObject SETS = JsonParser.parseString("{\"puff\": {\"first\": 0, \"count\": 4}}").getAsJsonObject();

    @Test
    void aSpriteNeverGrowsPastTheSizeCap() {
        SpriteDefinitions.Definition smoke = SpriteDefinitions.parse(JsonParser.parseString(
                "{\"sprite\": \"puff\", \"motion\": \"rise\", \"size\": [0.6, 1.2]}").getAsJsonObject(), SETS);

        assertEquals(SpriteDefinitions.MAX_SIZE, smoke.sizeStart(), 1.0E-6F);
        assertEquals(SpriteDefinitions.MAX_SIZE, smoke.sizeEnd(), 1.0E-6F);
    }

    @Test
    void aDecalMayReachAFullBlockButNoMore() {
        SpriteDefinitions.Definition ring = SpriteDefinitions.parse(JsonParser.parseString(
                "{\"sprite\": \"puff\", \"motion\": \"decal\", \"size\": [0.4, 2.0]}").getAsJsonObject(), SETS);

        assertEquals(0.4F, ring.sizeStart(), 1.0E-6F);
        assertEquals(SpriteDefinitions.MAX_DECAL_SIZE, ring.sizeEnd(), 1.0E-6F);
    }

    @Test
    void aLaidSpriteMayReachTheDecalCap() {
        SpriteDefinitions.Definition streak = SpriteDefinitions.parse(JsonParser.parseString(
                "{\"sprite\": \"puff\", \"motion\": \"streak\", \"size\": [0.55, 2.0]}").getAsJsonObject(), SETS);

        assertEquals(0.55F, streak.sizeStart(), 1.0E-6F);
        assertEquals(SpriteDefinitions.MAX_DECAL_SIZE, streak.sizeEnd(), 1.0E-6F);
    }

    @Test
    void aLaidSpriteFadesInAndOutSoOverlappingOnesHoldSteady() {
        assertEquals(0.0F, SpriteDefinitions.fade(0.0F), 1.0E-6F);
        assertEquals(1.0F, SpriteDefinitions.fade(0.25F), 1.0E-6F);
        assertEquals(1.0F, SpriteDefinitions.fade(0.6F), 1.0E-6F);
        assertEquals(0.0F, SpriteDefinitions.fade(1.0F), 1.0E-6F);
        for (float progress = 0.0F; progress <= 0.25F; progress += 0.05F) {
            assertEquals(1.0F, SpriteDefinitions.fade(progress) + SpriteDefinitions.fade(progress + 0.75F), 1.0E-5F);
        }
    }
}
