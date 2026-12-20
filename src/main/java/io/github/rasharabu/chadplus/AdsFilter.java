package io.github.rasharabu.chadplus;

import java.net.IDN;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AdsFilter {
    private static final Pattern SEPARATORS = Pattern.compile(
            "\\s*(?:\\[\\s*dot\\s*]|\\(\\s*dot\\s*\\)|\\[\\s*\\.\\s*]|[.。．｡])\\s*");
    private static final Pattern FORMAT = Pattern.compile("\\p{Cf}");
    private static final String LABEL = "[\\p{L}0-9](?:[\\p{L}0-9-]{0,61}[\\p{L}0-9])?";
    private static final Pattern ADDRESS = Pattern.compile(
            "(?<![\\p{L}0-9@._-])(?:(https?://))?(" + LABEL + "(?:\\." + LABEL + ")+)"
                    + "(?::[0-9]{1,5})?(?![\\p{L}0-9_-]|\\.[\\p{L}0-9])");
    private static final Pattern IPV4 = Pattern.compile("[0-9]{1,3}(?:\\.[0-9]{1,3}){3}");
    private static final Pattern IPV6 = Pattern.compile(
            "(?:https?://)?\\[(?=[0-9a-f:.]*:)[0-9a-f:.]{2,45}](?::[0-9]{1,5})?");

    private final Set<String> allowed;
    private final Set<String> suffixes;

    AdsFilter(List<String> allowed, List<String> suffixes) {
        Set<String> hosts = new HashSet<>();
        for (String entry : allowed) {
            hosts.add(host(entry));
        }
        this.allowed = Set.copyOf(hosts);

        Set<String> endings = new HashSet<>();
        for (String entry : suffixes) {
            endings.add(host(entry.startsWith(".") ? entry.substring(1) : entry));
        }
        this.suffixes = Set.copyOf(endings);
    }

    boolean blocks(String message) {
        String normalized = Normalizer.normalize(message, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        normalized = FORMAT.matcher(normalized).replaceAll("");
        normalized = SEPARATORS.matcher(normalized).replaceAll(".");
        Matcher ipv6 = IPV6.matcher(normalized);
        while (ipv6.find()) {
            String match = ipv6.group();
            if (!allowed.contains(match.substring(match.indexOf('[') + 1, match.indexOf(']')))) {
                return true;
            }
        }
        Matcher matcher = ADDRESS.matcher(normalized);
        while (matcher.find()) {
            String address = host(matcher.group(2));
            boolean ip = IPV4.matcher(address).matches();
            if (ip && !validIpv4(address)) {
                continue;
            }
            boolean advertised = matcher.group(1) != null || ip
                    || suffixes.contains(address.substring(address.lastIndexOf('.') + 1));
            if (advertised && !permitted(address)) {
                return true;
            }
        }
        return false;
    }

    private boolean permitted(String address) {
        if (allowed.contains(address)) {
            return true;
        }
        if (IPV4.matcher(address).matches()) {
            return false;
        }
        for (int dot = address.indexOf('.'); dot >= 0; dot = address.indexOf('.', dot + 1)) {
            if (allowed.contains(address.substring(dot + 1))) {
                return true;
            }
        }
        return false;
    }

    private static boolean validIpv4(String value) {
        for (String octet : value.split("\\.")) {
            if (Integer.parseInt(octet) > 255) {
                return false;
            }
        }
        return true;
    }

    private static String host(String value) {
        String host = value.strip().toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        try {
            return IDN.toASCII(host);
        } catch (IllegalArgumentException invalid) {
            return host;
        }
    }
}
