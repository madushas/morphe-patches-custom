package app.template.extension.extension;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class GmsCoreSupportPatchTest {

    @Test
    public void defaultsTargetMorpheMicroG8() {
        assertEquals("app.morphe", GmsCoreSupportPatch.getGmsCoreVendorGroupId());
        assertEquals("app.morphe.android.gms", GmsCoreSupportPatch.getGmsCorePackageName());
        assertEquals("app.morphe.gms.EXTENDED_ACCESS", GmsCoreSupportPatch.getExtendedAccessPermission());
    }

    @Test
    public void resolvesPackageAndPermissionAcrossVendorForms() {
        assertEquals("app.morphe.android.gms", GmsCoreSupportPatch.resolveGmsCorePackageName("app.morphe"));
        assertEquals("app.morphe.android.gms", GmsCoreSupportPatch.resolveGmsCorePackageName("app.morphe.android.gms"));
        assertEquals("app.revanced.android.gms", GmsCoreSupportPatch.resolveGmsCorePackageName("app.revanced"));
        assertEquals("app.revanced.android.gms", GmsCoreSupportPatch.resolveGmsCorePackageName("app.revanced.android.gms"));
        assertEquals("org.microg.gms", GmsCoreSupportPatch.resolveGmsCorePackageName("org.microg.gms"));
        assertEquals("app.morphe.android.gms", GmsCoreSupportPatch.resolveGmsCorePackageName(""));
        assertEquals("app.morphe.android.gms", GmsCoreSupportPatch.resolveGmsCorePackageName(null));

        assertEquals("app.morphe.gms.EXTENDED_ACCESS", GmsCoreSupportPatch.resolveExtendedAccessPermission("app.morphe"));
        assertEquals("app.morphe.gms.EXTENDED_ACCESS", GmsCoreSupportPatch.resolveExtendedAccessPermission("app.morphe.android.gms"));
        assertEquals("app.revanced.gms.EXTENDED_ACCESS", GmsCoreSupportPatch.resolveExtendedAccessPermission("app.revanced"));
        assertEquals("app.revanced.gms.EXTENDED_ACCESS", GmsCoreSupportPatch.resolveExtendedAccessPermission("app.revanced.android.gms"));
        assertEquals("org.microg.gms.EXTENDED_ACCESS", GmsCoreSupportPatch.resolveExtendedAccessPermission("org.microg.gms"));
        assertEquals("app.morphe.gms.EXTENDED_ACCESS", GmsCoreSupportPatch.resolveExtendedAccessPermission(""));
        assertEquals("app.morphe.gms.EXTENDED_ACCESS", GmsCoreSupportPatch.resolveExtendedAccessPermission(null));
    }

    @Test
    public void detectsHostLocationDeclaration() {
        org.junit.Assert.assertTrue(GmsCoreSupportPatch.hostDeclaresLocationPermission(
                new String[]{"android.permission.INTERNET", "android.permission.ACCESS_FINE_LOCATION"}));
        org.junit.Assert.assertTrue(GmsCoreSupportPatch.hostDeclaresLocationPermission(
                new String[]{"android.permission.ACCESS_COARSE_LOCATION"}));
        org.junit.Assert.assertFalse(GmsCoreSupportPatch.hostDeclaresLocationPermission(
                new String[]{"android.permission.INTERNET"}));
        org.junit.Assert.assertFalse(GmsCoreSupportPatch.hostDeclaresLocationPermission(null));
    }

    @Test
    public void microgLocationPermissionsTrackAndroidVersionAndMissingGrants() {
        assertEquals(2, GmsCoreSupportPatch.requiredMicrogLocationPermissions(28).length);
        assertEquals(3, GmsCoreSupportPatch.requiredMicrogLocationPermissions(29).length);
        assertEquals(3, GmsCoreSupportPatch.requiredMicrogLocationPermissions(35).length);

        int granted = android.content.pm.PackageManager.PERMISSION_GRANTED;
        int denied = android.content.pm.PackageManager.PERMISSION_DENIED;
        org.junit.Assert.assertFalse(GmsCoreSupportPatch.isMicrogLocationPermissionMissing(
                new int[]{granted, granted, granted}, 35));
        org.junit.Assert.assertTrue(GmsCoreSupportPatch.isMicrogLocationPermissionMissing(
                new int[]{denied, denied, denied}, 35));
        org.junit.Assert.assertTrue(GmsCoreSupportPatch.isMicrogLocationPermissionMissing(
                new int[]{granted, granted, denied}, 35));
        org.junit.Assert.assertFalse(GmsCoreSupportPatch.isMicrogLocationPermissionMissing(
                new int[]{granted, granted}, 28));
        org.junit.Assert.assertFalse(GmsCoreSupportPatch.isMicrogLocationPermissionMissing(
                null, 35));
    }
}
