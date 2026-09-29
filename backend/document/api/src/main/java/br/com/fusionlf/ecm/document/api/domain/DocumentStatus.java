package br.com.fusionlf.ecm.document.api.domain;

public enum DocumentStatus {
    DRAFT,
    PUBLISHED,
    ACTIVE,
    ARCHIVED;

    public boolean isPublishedLike() {
        return this == PUBLISHED || this == ACTIVE;
    }

    public static void checkTransition(DocumentStatus from, DocumentStatus to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("status transition requires from and to");
        }
        if (from == to) {
            return;
        }
        switch (from) {
            case DRAFT:
                if (to == PUBLISHED || to == ACTIVE) {
                    return;
                }
                break;
            case PUBLISHED:
            case ACTIVE:
                if (to == ARCHIVED) {
                    return;
                }
                break;
            case ARCHIVED:
                break;
        }
        throw new IllegalStateException("Illegal status transition: " + from + " -> " + to);
    }
}
