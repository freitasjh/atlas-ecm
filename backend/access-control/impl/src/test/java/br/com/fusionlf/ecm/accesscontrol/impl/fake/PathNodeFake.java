package br.com.fusionlf.ecm.accesscontrol.impl.fake;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class PathNodeFake {

    private PathNodeFake() {
    }

    public static PathNode fake() {
        return new PathNode(UUID.randomUUID(), 0, true);
    }

    public static PathNode fake(UUID id, boolean inheritPermissions) {
        return new PathNode(id, 0, inheritPermissions);
    }

    public static List<PathNode> chain(int depth) {
        List<PathNode> chain = new ArrayList<>(depth);
        for (int i = 0; i < depth; i++) {
            chain.add(new PathNode(UUID.randomUUID(), i + 1, true));
        }
        return chain;
    }
}
