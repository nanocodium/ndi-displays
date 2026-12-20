package dev.nano.ndidisplays.testkit;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** Values nobody types by hand: NaN, infinities, extremes, empty and oversized strings. */
final class Fuzz {
    private static final float[] FLOATS = {0, -0.0F, 1, -1, 0.5F, 90, 180, -360, 1e-30F, 1e9F, -1e9F,
            Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE, Float.MIN_VALUE};
    private static final int[] INTS = {0, 1, -1, 2, 3, 7, 16, 30, 60, 255, 256, 1080, 65536,
            Integer.MAX_VALUE, Integer.MIN_VALUE, -65536};
    private static final String[] STRINGS = {"", " ", "Test Pattern", "OBS (PC)", "§4\u0000\n\t", "💡🎥".repeat(8),
            "%s %d %n", "../../etc", "a".repeat(120), "http://", "\"'<>&", "مرحبا"};

    final Random random;

    Fuzz(long seed) {
        random = new Random(seed);
    }

    float aFloat() {
        return random.nextInt(3) == 0 ? (random.nextFloat() - 0.5F) * 200 : FLOATS[random.nextInt(FLOATS.length)];
    }

    int anInt() {
        return random.nextInt(3) == 0 ? random.nextInt(12) : INTS[random.nextInt(INTS.length)];
    }

    String aString() {
        return STRINGS[random.nextInt(STRINGS.length)];
    }

    /** A packet record with random contents; block positions and entity ids come from the caller. */
    <T> T record(Class<T> type, BlockPos pos, UUID id) throws ReflectiveOperationException {
        RecordComponent[] parts = type.getRecordComponents();
        Class<?>[] types = new Class<?>[parts.length];
        Object[] values = new Object[parts.length];
        for (int i = 0; i < parts.length; i++) {
            types[i] = parts[i].getType();
            values[i] = value(parts[i].getType(), parts[i].getGenericType(), pos, id);
        }
        Constructor<T> constructor = type.getDeclaredConstructor(types);
        constructor.setAccessible(true);
        return constructor.newInstance(values);
    }

    private Object value(Class<?> type, Type generic, BlockPos pos, UUID id) throws ReflectiveOperationException {
        if (type == float.class) return aFloat();
        if (type == double.class) return (double) aFloat();
        if (type == int.class) return anInt();
        if (type == long.class) return (long) anInt() << random.nextInt(32);
        if (type == boolean.class) return random.nextBoolean();
        if (type == byte.class) return (byte) anInt();
        if (type == short.class) return (short) anInt();
        if (type == String.class) return aString();
        if (type == BlockPos.class) return pos;
        if (type == UUID.class) return id;
        if (type == Vec3.class) return new Vec3(aFloat(), aFloat(), aFloat());
        if (type == CompoundTag.class) return tag(2);
        if (type.isEnum()) return type.getEnumConstants()[random.nextInt(type.getEnumConstants().length)];
        if (type.isArray()) {
            int n = random.nextInt(20);
            Object array = Array.newInstance(type.getComponentType(), n);
            for (int i = 0; i < n; i++) {
                Array.set(array, i, value(type.getComponentType(), type.getComponentType(), pos, id));
            }
            return array;
        }
        if (type == List.class && generic instanceof ParameterizedType p
                && p.getActualTypeArguments()[0] instanceof Class<?> element) {
            List<Object> list = new ArrayList<>();
            for (int n = random.nextInt(6); n > 0; n--) {
                list.add(value(element, element, pos, id));
            }
            return list;
        }
        if (type.isRecord()) return record(type, pos, id);
        throw new NoSuchMethodException("no generator for " + type);
    }

    Tag anyTag(int depth) {
        return switch (random.nextInt(depth > 0 ? 9 : 7)) {
            case 0 -> FloatTag.valueOf(aFloat());
            case 1 -> IntTag.valueOf(anInt());
            case 2 -> StringTag.valueOf(aString());
            case 3 -> ByteTag.valueOf((byte) anInt());
            case 4 -> DoubleTag.valueOf(aFloat());
            case 5 -> LongTag.valueOf(random.nextLong());
            case 6 -> new CompoundTag();
            case 7 -> {
                ListTag list = new ListTag();
                for (int n = random.nextInt(4); n > 0; n--) {
                    list.add(tag(depth - 1));
                }
                yield list;
            }
            default -> tag(depth - 1);
        };
    }

    private CompoundTag tag(int depth) {
        CompoundTag tag = new CompoundTag();
        for (int n = random.nextInt(5); n > 0; n--) {
            tag.put("k" + n, anyTag(depth));
        }
        return tag;
    }

    /** Replaces about half the values of a real save with hostile ones: the keys stay plausible. */
    CompoundTag corrupt(CompoundTag saved) {
        CompoundTag out = saved.copy();
        for (String key : saved.getAllKeys()) {
            if (key.equals("id") || key.equals("x") || key.equals("y") || key.equals("z")) {
                continue;
            }
            int roll = random.nextInt(10);
            Tag value = saved.get(key);
            if (roll < 3) {
                // Same type, hostile value: what a bad edit or an older version would leave.
                if (value instanceof FloatTag) out.putFloat(key, aFloat());
                else if (value instanceof IntTag) out.putInt(key, anInt());
                else if (value instanceof DoubleTag) out.putDouble(key, aFloat());
                else if (value instanceof StringTag) out.putString(key, aString());
                else if (value instanceof LongTag) out.putLong(key, random.nextLong());
                else if (value instanceof CompoundTag c) out.put(key, corrupt(c));
                else out.put(key, anyTag(1));
            } else if (roll < 5) {
                out.put(key, anyTag(2));
            } else if (roll < 6) {
                out.remove(key);
            }
        }
        return out;
    }
}
