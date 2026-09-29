package br.com.fusionlf.ecm.accesscontrol.api.domain;

public record RootAccessState(boolean validManage) {

    public boolean isReady() {
        return validManage;
    }

    public static RootAccessState ready() {
        return new RootAccessState(true);
    }

    public static RootAccessState noValidManage() {
        return new RootAccessState(false);
    }
}
