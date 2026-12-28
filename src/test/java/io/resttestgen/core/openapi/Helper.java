package io.resttestgen.core.openapi;

import com.google.gson.Gson;
import io.resttestgen.core.datatype.NormalizedParameterName;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Helper {

    public static Map<String, Object> getJSONMap (String pathname) throws IOException {
        Gson gson = new Gson();
        File operationJSON = new File(pathname);
        Reader reader = Files.newBufferedReader(Paths.get(operationJSON.getAbsolutePath()));
        Map<String, Object> operationMap = gson.fromJson(reader, Map.class);

        return operationMap;
    }

    public static void setNormalizer() {
        List<String> disNames = new ArrayList<>();
        disNames.add("id");
        disNames.add("name");
        NormalizedParameterName.setQualifiableNames(disNames);
    }
}
