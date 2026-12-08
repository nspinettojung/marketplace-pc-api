package com.marketplace.compatibility.api;

import com.marketplace.compatibility.catalog.CatalogClient;
import com.marketplace.compatibility.catalog.CatalogUnavailableException;
import com.marketplace.compatibility.catalog.CatalogComponent;
import com.marketplace.compatibility.catalog.ComponentNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CompatibilityFlowIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired FakeCatalog catalog;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeCatalog catalogClient() {
            return new FakeCatalog();
        }
    }

    static class FakeCatalog implements CatalogClient {

        private final Map<String, CatalogComponent> components = new LinkedHashMap<>();
        private boolean unavailable;

        @Override
        public CatalogComponent findComponent(String componentId) {
            if (unavailable) {
                throw new CatalogUnavailableException();
            }
            CatalogComponent component = components.get(componentId);
            if (component == null) {
                throw new ComponentNotFoundException(componentId);
            }
            return component;
        }

        void put(CatalogComponent component) {
            components.put(component.id(), component);
        }

        void reset() {
            components.clear();
            unavailable = false;
        }
    }

    @BeforeEach
    void setUp() {
        catalog.reset();
        catalog.put(component("cpu-am5", "CPU", Map.of(
                "socket", "AM5",
                "series", "Ryzen 9000")));
        catalog.put(component("cpu-intel", "CPU", Map.of(
                "socket", "LGA1700",
                "series", "Core 14000")));
        catalog.put(component("cpu-no-series", "CPU", Map.of(
                "socket", "AM5")));

        catalog.put(component("mobo-am5", "MOTHERBOARD", Map.of(
                "socket", "AM5",
                "supported_cpu_series", "Ryzen 7000,Ryzen 9000",
                "bios_supports_series", "Ryzen 7000,Ryzen 9000",
                "memory_type", "DDR5",
                "memory_slots", "4",
                "max_memory_gb", "128",
                "max_memory_speed_mhz", "6400",
                "form_factor", "ATX")));
        catalog.put(component("mobo-am5-old-chipset", "MOTHERBOARD", Map.of(
                "socket", "AM5",
                "supported_cpu_series", "Ryzen 7000",
                "bios_supports_series", "Ryzen 7000,Ryzen 9000",
                "memory_type", "DDR5",
                "memory_slots", "4",
                "max_memory_gb", "128",
                "max_memory_speed_mhz", "6400",
                "form_factor", "ATX")));
        catalog.put(component("mobo-am5-old-bios", "MOTHERBOARD", Map.of(
                "socket", "AM5",
                "supported_cpu_series", "Ryzen 7000,Ryzen 9000",
                "bios_supports_series", "Ryzen 7000",
                "memory_type", "DDR5",
                "memory_slots", "4",
                "max_memory_gb", "128",
                "max_memory_speed_mhz", "6400",
                "form_factor", "ATX")));
        catalog.put(component("mobo-intel", "MOTHERBOARD", Map.of(
                "socket", "LGA1700",
                "supported_cpu_series", "Core 14000",
                "bios_supports_series", "Core 14000",
                "memory_type", "DDR5",
                "memory_slots", "4",
                "max_memory_gb", "192",
                "max_memory_speed_mhz", "7200",
                "form_factor", "ATX")));

        catalog.put(component("ram-ddr5", "RAM", Map.of(
                "memory_type", "DDR5",
                "modules", "2",
                "capacity_gb", "32",
                "speed_mhz", "6000")));
        catalog.put(component("ram-ddr5-fast", "RAM", Map.of(
                "memory_type", "DDR5",
                "modules", "2",
                "capacity_gb", "32",
                "speed_mhz", "7200")));
        catalog.put(component("ram-single", "RAM", Map.of(
                "memory_type", "DDR5",
                "modules", "1",
                "capacity_gb", "16",
                "speed_mhz", "6000")));
        catalog.put(component("ram-big", "RAM", Map.of(
                "memory_type", "DDR5",
                "modules", "2",
                "capacity_gb", "128",
                "speed_mhz", "6000")));
        catalog.put(component("ram-ddr4", "RAM", Map.of(
                "memory_type", "DDR4",
                "modules", "2",
                "capacity_gb", "16",
                "speed_mhz", "3200")));
        catalog.put(component("gpu-1", "GPU", Map.of("brand", "NVIDIA")));
    }

    @Test
    void validatesCompatibleBuild() throws Exception {
        validate(request("cpu-am5", "mobo-am5", rams(ram("ram-ddr5", 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rulesVersion").value("v1"))
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.issues.length()").value(0));
    }

    @Test
    void detectsSocketMismatch() throws Exception {
        validate(request("cpu-intel", "mobo-am5", rams(ram("ram-ddr5", 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.issues[*].code",
                        hasItem("CPU_MOBO_SOCKET_MISMATCH")))
                .andExpect(jsonPath("$.issues[?(@.code == 'CPU_MOBO_SOCKET_MISMATCH')]"
                        + ".components", hasItem(hasItems("cpu-intel", "mobo-am5"))));
    }

    @Test
    void detectsUnsupportedChipset() throws Exception {
        validate(request("cpu-am5", "mobo-am5-old-chipset", rams(ram("ram-ddr5", 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.issues[*].code",
                        hasItem("CPU_MOBO_CHIPSET_UNSUPPORTED")))
                .andExpect(jsonPath("$.issues[*].code",
                        not(hasItem("CPU_MOBO_BIOS_UPDATE"))));
    }

    @Test
    void warnsWhenBiosUpdateIsNeeded() throws Exception {
        validate(request("cpu-am5", "mobo-am5-old-bios", rams(ram("ram-ddr5", 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.issues.length()").value(1))
                .andExpect(jsonPath("$.issues[0].code").value("CPU_MOBO_BIOS_UPDATE"))
                .andExpect(jsonPath("$.issues[0].severity").value("WARNING"));
    }

    @Test
    void detectsRamTypeMismatch() throws Exception {
        validate(request("cpu-am5", "mobo-am5", rams(ram("ram-ddr4", 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.issues[*].code",
                        hasItem("MOBO_RAM_TYPE_MISMATCH")))
                .andExpect(jsonPath("$.issues[?(@.code == 'MOBO_RAM_TYPE_MISMATCH')]"
                        + ".components", hasItem(hasItems("mobo-am5", "ram-ddr4"))));
    }

    @Test
    void detectsRamSlotsExceeded() throws Exception {
        validate(request("cpu-am5", "mobo-am5", rams(ram("ram-ddr5", 3))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.issues[*].code",
                        hasItem("MOBO_RAM_SLOTS_EXCEEDED")));
    }

    @Test
    void detectsRamCapacityExceeded() throws Exception {
        validate(request("cpu-am5", "mobo-am5", rams(ram("ram-big", 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.issues[*].code",
                        hasItem("MOBO_RAM_CAPACITY_EXCEEDED")))
                .andExpect(jsonPath("$.issues[*].code",
                        not(hasItem("MOBO_RAM_SLOTS_EXCEEDED"))));
    }

    @Test
    void warnsWhenRamSpeedIsReduced() throws Exception {
        validate(request("cpu-am5", "mobo-am5", rams(ram("ram-ddr5-fast", 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.issues.length()").value(1))
                .andExpect(jsonPath("$.issues[0].code").value("MOBO_RAM_SPEED_REDUCED"))
                .andExpect(jsonPath("$.issues[0].severity").value("WARNING"));
    }

    @Test
    void informsDualChannelWithSingleModule() throws Exception {
        validate(request("cpu-am5", "mobo-am5", rams(ram("ram-single", 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.issues.length()").value(1))
                .andExpect(jsonPath("$.issues[0].code").value("RAM_DUAL_CHANNEL_INFO"))
                .andExpect(jsonPath("$.issues[0].severity").value("INFO"));
    }

    @Test
    void reportsMultipleIssuesOrderedBySeverity() throws Exception {
        validate(request("cpu-intel", "mobo-am5-old-bios", rams(ram("ram-single", 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.issues.length()").value(4))
                .andExpect(jsonPath("$.issues[0].severity").value("ERROR"))
                .andExpect(jsonPath("$.issues[1].severity").value("ERROR"))
                .andExpect(jsonPath("$.issues[2].severity").value("WARNING"))
                .andExpect(jsonPath("$.issues[3].severity").value("INFO"));
    }

    @Test
    void allowsValidatingOnlyCpuAndMotherboard() throws Exception {
        validate(request("cpu-am5", "mobo-am5", "[]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.issues.length()").value(0));
    }

    @Test
    void returnsNotFoundForUnknownComponent() throws Exception {
        validate(request("no-existe", "mobo-am5", rams(ram("ram-ddr5", 2))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(containsString("no-existe")));
    }

    @Test
    void rejectsWrongCategory() throws Exception {
        validate(request("ram-ddr5", "mobo-am5", rams(ram("ram-ddr5", 2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("categoría CPU")));
    }

    @Test
    void rejectsRamInWrongSlot() throws Exception {
        validate(request("cpu-am5", "mobo-am5", rams(ram("gpu-1", 1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("categoría RAM")));
    }

    @Test
    void rejectsMissingSpecifications() throws Exception {
        validate(request("cpu-no-series", "mobo-am5", rams(ram("ram-ddr5", 2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("series")));
    }

    @Test
    void rejectsMissingIds() throws Exception {
        validate("""
                {"cpuId":"","motherboardId":"mobo-am5","rams":[]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("obligatorios")));

        validate(request("cpu am5", "mobo-am5", rams(ram("ram-ddr5", 1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("cpuId inválido")));
    }

    @Test
    void rejectsInvalidRamQuantity() throws Exception {
        validate(request("cpu-am5", "mobo-am5", rams(ram("ram-ddr5", 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("entre 1 y 999")));

        validate(request("cpu-am5", "mobo-am5", rams(ram("ram-ddr5", 1000))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("entre 1 y 999")));
    }

    @Test
    void rejectsTooManyRamModules() throws Exception {
        StringBuilder items = new StringBuilder();
        for (int index = 0; index < 21; index++) {
            if (index > 0) {
                items.append(',');
            }
            items.append(ram("ram-" + index, 1));
        }
        validate(request("cpu-am5", "mobo-am5", "[" + items + "]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("20")));
    }

    @Test
    void returnsBadGatewayWhenCatalogIsUnavailable() throws Exception {
        catalog.unavailable = true;

        validate(request("cpu-am5", "mobo-am5", rams(ram("ram-ddr5", 2))))
                .andExpect(status().isBadGateway());
    }

    @Test
    void exposesVersionedRules() throws Exception {
        mockMvc.perform(get("/api/v1/compatibility/rules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("v1"))
                .andExpect(jsonPath("$.rules.length()").value(8))
                .andExpect(jsonPath("$.rules[0].code").value("CPU_MOBO_SOCKET_MISMATCH"))
                .andExpect(jsonPath("$.rules[0].severity").value("ERROR"))
                .andExpect(jsonPath("$.rules[7].code").value("RAM_DUAL_CHANNEL_INFO"))
                .andExpect(jsonPath("$.rules[7].severity").value("INFO"));
    }

    private ResultActions validate(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/compatibility/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String request(String cpuId, String motherboardId, String rams) {
        return """
                {"cpuId":"%s","motherboardId":"%s","rams":%s}"""
                .formatted(cpuId, motherboardId, rams);
    }

    private String rams(String... items) {
        return "[" + String.join(",", items) + "]";
    }

    private String ram(String productId, int quantity) {
        return """
                {"productId":"%s","quantity":%d}""".formatted(productId, quantity);
    }

    private CatalogComponent component(String id, String category, Map<String, String> specifications) {
        return new CatalogComponent(id, id, category, specifications);
    }
}
