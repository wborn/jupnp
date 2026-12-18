/*
 * Copyright (C) 2011-2026 4th Line GmbH, Switzerland and others
 *
 * The contents of this file are subject to the terms of the
 * Common Development and Distribution License Version 1 or later
 * ("CDDL") (collectively, the "License"). You may not use this file
 * except in compliance with the License. See LICENSE.txt for more
 * information.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 * SPDX-License-Identifier: CDDL-1.0
 */
package org.jupnp.resources;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.jupnp.UpnpService;
import org.jupnp.binding.xml.DescriptorBindingException;
import org.jupnp.binding.xml.DeviceDescriptorBinder;
import org.jupnp.binding.xml.RecoveringUDA10DeviceDescriptorBinderImpl;
import org.jupnp.binding.xml.UDA10DeviceDescriptorBinderImpl;
import org.jupnp.binding.xml.UDA10DeviceDescriptorBinderSAXImpl;
import org.jupnp.data.SampleData;
import org.jupnp.mock.MockUpnpService;
import org.jupnp.mock.MockUpnpServiceConfiguration;
import org.jupnp.model.meta.RemoteDevice;
import org.jupnp.model.types.DeviceType;
import org.jupnp.model.types.UDADeviceType;
import org.jupnp.util.io.IO;

/**
 * @author Christian Bauer
 */
class InvalidUDA10DeviceDescriptorParsingTest {

    static String[][] getStrict() {
        return new String[][] { { "/invalidxml/device/atb_miviewtv.xml" }, { "/invalidxml/device/doubletwist.xml" },
                { "/invalidxml/device/eyetv_netstream_sat.xml" }, { "/invalidxml/device/makemkv.xml" },
                { "/invalidxml/device/tpg.xml" }, { "/invalidxml/device/ceton_infinitv.xml" },
                { "/invalidxml/device/zyxel_miviewtv.xml" }, { "/invalidxml/device/perfectwave.xml" },
                { "/invalidxml/device/escient.xml" }, { "/invalidxml/device/eyecon.xml" },
                { "/invalidxml/device/kodak.xml" }, { "/invalidxml/device/plutinosoft.xml" },
                { "/invalidxml/device/samsung.xml" }, { "/invalidxml/device/philips_hue.xml" },
                { "/invalidxml/device/awox.xml" }, };
    }

    static String[][] getRecoverable() {
        return new String[][] { { "/invalidxml/device/missing_namespaces.xml" }, { "/invalidxml/device/ushare.xml" },
                { "/invalidxml/device/lg.xml" },
                // TODO: This test is currently failing!
                // {"/invalidxml/device/readydlna.xml"},
        };
    }

    static String[][] getUnrecoverable() {
        return new String[][] { { "/invalidxml/device/unrecoverable/pms.xml" }, { "/invalidxml/device/philips.xml" },
                { "/invalidxml/device/simplecenter.xml" }, { "/invalidxml/device/ums.xml" }, };
    }

    static List<DeviceDescriptorBinder> getBinders() {
        return List.of(new UDA10DeviceDescriptorBinderImpl(), new UDA10DeviceDescriptorBinderSAXImpl(),
                new RecoveringUDA10DeviceDescriptorBinderImpl());
    }

    static Stream<Arguments> getInvalidDeviceTypes() {
        return getBinders().stream().flatMap(binder -> Stream.of(
                // TODO: UPNP VIOLATION: A device with the Portable SDK for UPnP devices 1.6.19 declares the
                // notification type of root devices as its device type
                "<deviceType>upnp:rootdevice</deviceType>",
                // TODO: UPNP VIOLATION: Awox Media Renderer declares an empty device type
                "<deviceType></deviceType>", "<deviceType/>",
                // No device type
                "",
                // No URN, no version
                "<deviceType>MediaRenderer</deviceType>",
                "<deviceType>urn:schemas-upnp-org:device:MediaRenderer</deviceType>")
                .map(deviceType -> Arguments.of(binder, deviceType)));
    }

    private static class Binder extends UDA10DeviceDescriptorBinderImpl {
        static URI parse(String uri) {
            return parseURI(uri);
        }
    }

    @Test
    void unusualUrisDoNotFail() {
        assertEquals(URI.create("http://..."), Binder.parse("http://..."));
        assertEquals(URI.create("./_urn:foobar"), Binder.parse("_urn:foobar"));
        assertNull(Binder.parse("http://%"));
    }

    /* ############################## TEST FAILURE ############################ */

    @ParameterizedTest
    @MethodSource("getRecoverable")
    void readFailure(String recoverable) {
        assertThrows(DescriptorBindingException.class, () -> readDevice(recoverable, new MockUpnpService()));
    }

    @ParameterizedTest
    @MethodSource("getUnrecoverable")
    void readRecoveringFailure(String unrecoverable) {
        assertThrows(Exception.class,
                () -> readDevice(unrecoverable, new MockUpnpService(new MockUpnpServiceConfiguration() {
                    @Override
                    public DeviceDescriptorBinder getDeviceDescriptorBinderUDA10() {
                        return new RecoveringUDA10DeviceDescriptorBinderImpl();
                    }
                })));
    }

    @Test
    void readRecoveringFailureParserMessageQuotingDescriptor() throws Exception {
        // The parser quotes the unsupported XML version in its message, so the sender of the descriptor chooses the
        // text in which the recovering binder looks for an unbound namespace prefix
        String descriptorXml = "<?xml version='" + "The prefix \"".repeat(20_000)
                + "'?><root xmlns=\"urn:schemas-upnp-org:device-1-0\"></root>";

        assertRecoveringFailsInTime(descriptorXml);
    }

    @Test
    void readRecoveringFailureMissingNamespaceWithoutClosingRoot() throws Exception {
        // An unbound namespace prefix makes the recovering binder look for the body of the <root> element
        String descriptorXml = "<root xmlns=\"urn:schemas-upnp-org:device-1-0\"><dlna:X_DLNADOC/>"
                + "<root>".repeat(40_000);

        assertRecoveringFailsInTime(descriptorXml);
    }

    private void assertRecoveringFailsInTime(String descriptorXml) throws Exception {
        RemoteDevice device = new RemoteDevice(SampleData.createRemoteDeviceIdentity());
        DeviceDescriptorBinder binder = new RecoveringUDA10DeviceDescriptorBinderImpl();

        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertThrows(DescriptorBindingException.class, () -> binder.describe(device, descriptorXml)));
    }

    /* ############################## TEST SUCCESS ############################ */

    @ParameterizedTest
    @MethodSource("getStrict")
    void readDefault(String strict) throws Exception {
        readDevice(strict, new MockUpnpService());
    }

    @ParameterizedTest
    @MethodSource("getStrict")
    void readSAX(String strict) throws Exception {
        readDevice(strict, new MockUpnpService(new MockUpnpServiceConfiguration() {
            @Override
            public DeviceDescriptorBinder getDeviceDescriptorBinderUDA10() {
                return new UDA10DeviceDescriptorBinderSAXImpl();
            }
        }));
    }

    @ParameterizedTest
    @MethodSource("getStrict")
    void readRecoveringStrict(String strict) throws Exception {
        readDevice(strict, new MockUpnpService(new MockUpnpServiceConfiguration() {
            @Override
            public DeviceDescriptorBinder getDeviceDescriptorBinderUDA10() {
                return new RecoveringUDA10DeviceDescriptorBinderImpl();
            }
        }));
    }

    @ParameterizedTest
    @MethodSource("getRecoverable")
    void readRecovering(String recoverable) throws Exception {
        readDevice(recoverable, new MockUpnpService(new MockUpnpServiceConfiguration() {
            @Override
            public DeviceDescriptorBinder getDeviceDescriptorBinderUDA10() {
                return new RecoveringUDA10DeviceDescriptorBinderImpl();
            }
        }));
    }

    @ParameterizedTest
    @MethodSource("getInvalidDeviceTypes")
    void readInvalidDeviceType(DeviceDescriptorBinder binder, String deviceType) throws Exception {
        RemoteDevice device = binder.describe(new RemoteDevice(SampleData.createRemoteDeviceIdentity()),
                createDescriptor(deviceType, "<deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>"));

        // Only the type is replaced, the device is not rejected
        assertEquals(new DeviceType("jupnp-org", DeviceType.UNKNOWN, 1), device.getType());
        assertEquals("Root", device.getDetails().getFriendlyName());
        assertEquals(1, device.getEmbeddedDevices().length);
        assertEquals(new UDADeviceType("MediaRenderer", 1), device.getEmbeddedDevices()[0].getType());
    }

    @ParameterizedTest
    @MethodSource("getBinders")
    void readInvalidEmbeddedDeviceType(DeviceDescriptorBinder binder) throws Exception {
        RemoteDevice device = binder.describe(new RemoteDevice(SampleData.createRemoteDeviceIdentity()),
                createDescriptor("<deviceType>urn:schemas-upnp-org:device:MediaServer:1</deviceType>",
                        "<deviceType>upnp:rootdevice</deviceType>"));

        assertEquals(new UDADeviceType("MediaServer", 1), device.getType());
        assertEquals(1, device.getEmbeddedDevices().length);
        assertEquals(new DeviceType("jupnp-org", DeviceType.UNKNOWN, 1), device.getEmbeddedDevices()[0].getType());
        assertEquals("Embedded", device.getEmbeddedDevices()[0].getDetails().getFriendlyName());
    }

    private static String createDescriptor(String rootDeviceType, String embeddedDeviceType) {
        return "<root xmlns=\"urn:schemas-upnp-org:device-1-0\">"
                + "<specVersion><major>1</major><minor>0</minor></specVersion><device>" + rootDeviceType
                + "<UDN>uuid:2e975c13-a3c5-4d1e-9825-f0b18011a4bd</UDN><friendlyName>Root</friendlyName>"
                + "<manufacturer>xyz</manufacturer><modelName>xyz</modelName><deviceList><device>" + embeddedDeviceType
                + "<UDN>uuid:6b1d3c5e-8f0a-4d1e-9825-f0b18011a4bd</UDN><friendlyName>Embedded</friendlyName>"
                + "<manufacturer>xyz</manufacturer><modelName>xyz</modelName></device></deviceList></device></root>";
    }

    protected void readDevice(String invalidXMLFile, UpnpService upnpService) throws Exception {
        RemoteDevice device = new RemoteDevice(SampleData.createRemoteDeviceIdentity());
        upnpService.getConfiguration().getDeviceDescriptorBinderUDA10().describe(device,
                IO.readLines(getClass().getResourceAsStream(invalidXMLFile)));
    }
}
