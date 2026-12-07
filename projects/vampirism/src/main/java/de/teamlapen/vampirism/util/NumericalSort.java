package de.teamlapen.vampirism.util;

import net.minecraft.resources.Identifier;
import org.apache.commons.lang3.math.NumberUtils;

import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class NumericalSort implements Comparator<Identifier> {

    public static final NumericalSort INSTANCE = new NumericalSort();

    private static final Pattern CHUNK = Pattern.compile("\\d+|\\D+");

    @Override
    public int compare(Identifier o1, Identifier o2) {
        int i = o1.getNamespace().compareTo(o2.getNamespace());
        if (i != 0) return i;
        return compareNaturally(o1.getPath(), o2.getPath());
    }

    private static int compareNaturally(String a, String b) {
        Matcher ma = CHUNK.matcher(a);
        Matcher mb = CHUNK.matcher(b);
        while (ma.find() && mb.find()) {
            String ca = ma.group();
            String cb = mb.group();
            int cmp = NumberUtils.isDigits(ca) && NumberUtils.isDigits(cb)
                    ? Integer.compare(NumberUtils.toInt(ca), NumberUtils.toInt(cb))
                    : ca.compareTo(cb);
            if (cmp != 0) return cmp;
        }
        return a.length() - b.length();
    }
}
