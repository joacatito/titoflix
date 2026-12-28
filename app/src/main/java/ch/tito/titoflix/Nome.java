package ch.tito.titoflix;
/** Para casar canais pelo nome: "Discovery World FHD [H265]" e "DISCOVERY WORLD SD" viram a mesma chave. */
final class Nome {
    static String chave(String nome) {
        String s = Banco.simples(nome).replaceAll("[\\[(][^\\[()\\]]{0,80}[\\])]", " ").replace("&", " e ").replace("+", " plus ").replaceAll("[^a-z0-9]+", " ");
        s = s.replaceAll("\\b(uhd|fhd|hd|sd|4k|8k|h ?26[45]|hevc|full|hq|lq|alt|alternativo|opcao|1080p?|720p?|480p?)\\b", " ").replaceFirst("^\\s*(br|canal)\\s+(?=\\S)", "").replaceAll("\\s+", "");
        return s.isEmpty() ? Banco.simples(nome).replaceAll("\\W+", "") : s;
    }
}
