package br.com.fusionlf.ecm.document.api.domain;

public class FolderFilter {

    private String q;

    public FolderFilter() {
    }

    public FolderFilter(String q) {
        this.q = q;
    }

    public String getQ() {
        return q;
    }

    public void setQ(String q) {
        this.q = q;
    }
}
