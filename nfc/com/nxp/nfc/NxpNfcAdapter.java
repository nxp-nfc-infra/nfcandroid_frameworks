/*
 *
 *  The original Work has been changed by NXP.
 *
 *  Copyright 2013-2021,2023, 2026 NXP
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 */

package com.nxp.nfc;
import android.annotation.RequiresPermission;
import android.nfc.INfcAdapter;
import android.nfc.NfcAdapter;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.util.Log;
import com.nxp.nfc.NfcTDAInfo;
import com.nxp.nfc.DynamicPowerResult;
import com.nxp.nfc.TdaResult;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

public final class NxpNfcAdapter {
  private static final String TAG = "NXPNFC";
  // Guarded by NfcAdapter.class
  static boolean sIsInitialized = false;

  /**
   * The NfcAdapter object for each application context.
   * There is a 1-1 relationship between application context and
   * NfcAdapter object.
   */
  static HashMap<NfcAdapter, NxpNfcAdapter> sNfcAdapters =
      new HashMap(); // guard by NfcAdapter.class
    // Final after first constructor, except for
    // attemptDeadServiceRecovery() when NFC crashes - we accept a best effort
    // recovery
  private static INxpNfcAdapter sNxpService;
  private static INfcAdapter sService;
  private static INxpNfcTDA sNxpTdaService;
  private IHidTagCallback mHidTagCallback = new IHidTagCallback.Stub() {
      @Override
      public void onHidTagNotification(byte[] ntf) {
          if (mHidTagAppCallback != null && mAppExecutor != null) {
              mAppExecutor.execute(() -> {
                  mHidTagAppCallback.onHidTagNotification(ntf);
              });
          }
      }
  };
  private HidTagCallback mHidTagAppCallback = null;
  private Executor mAppExecutor = null;
  private byte STATUS_UNKWNON_ERROR = (byte)0xFF;

  private NxpNfcAdapter() {}
  /**
   * Returns the NxpNfcAdapter for application context,
   * or throws if NFC is not available.
   * @hide
   */
  public static synchronized NxpNfcAdapter
  getNxpNfcAdapter(NfcAdapter adapter) {
    if (!sIsInitialized) {
      if (adapter == null) {
        Log.v(TAG, "could not find NFC support");
        throw new UnsupportedOperationException();
      }
      sService = getServiceInterface();
      if (sService == null) {
        Log.e(TAG, "could not retrieve NFC service");
        throw new UnsupportedOperationException();
      }
      sNxpTdaService = getNxpNfcTdaAdapterInterface();
      if (sNxpTdaService == null) {
        Log.e(TAG, "could not retrieve NXP NFC TDA service");
        throw new UnsupportedOperationException();
      }
      sNxpService = getNxpNfcAdapterInterface();
      if (sNxpService == null) {
        Log.e(TAG, "could not retrieve NXP NFC service");
        throw new UnsupportedOperationException();
      }
      sIsInitialized = true;
    }
    NxpNfcAdapter nxpAdapter = sNfcAdapters.get(adapter);
    if (nxpAdapter == null) {
      nxpAdapter = new NxpNfcAdapter();
      sNfcAdapters.put(adapter, nxpAdapter);
    }
    return nxpAdapter;
  }

  /** get handle to NFC service interface */
  private static INfcAdapter getServiceInterface() {
    /* get a handle to NFC service */
    IBinder b = ServiceManager.getService("nfc");
    if (b == null) {
      return null;
    }
    return INfcAdapter.Stub.asInterface(b);
  }

  /**
   * NFC service dead - attempt best effort recovery
   * @hide
   */
  private static void attemptDeadServiceRecovery(Exception e) {
    Log.e(TAG, "Service dead - attempting to recover", e);
    INfcAdapter service = getServiceInterface();
    if (service == null) {
      Log.e(TAG, "could not retrieve NFC service during service recovery");
      return;
    }

    sService = service;
    sNxpTdaService = getNxpNfcTdaAdapterInterface();
    sNxpService = getNxpNfcAdapterInterface();
    return;
  }
   /**
     * @hide
     */
    public static INxpNfcAdapter getNxpNfcAdapterInterface() {
      if (sService == null) {
        throw new UnsupportedOperationException(
            "You need a reference from NfcAdapter to use the "
            + " NXP NFC APIs");
      }
      try {
        IBinder b = sService.getNfcAdapterVendorInterface("nxp");
        if (b == null) {
          return null;
        }
        return INxpNfcAdapter.Stub.asInterface(b);
      } catch (RemoteException e) {
        return null;
      }
    }
  /**
   * @hide
   */
  public static INxpNfcTDA getNxpNfcTdaAdapterInterface() {
    if (sService == null) {
      throw new UnsupportedOperationException(
          "You need a reference from NfcAdapter to use the "
          + " NXP NFC APIs");
    }
    try {
      IBinder b = sService.getNxpNfcTdaAdapterVendorInterface("nxp_nfc_tda");
      if (b == null) {
        return null;
      }
      return INxpNfcTDA.Stub.asInterface(b);
    } catch (RemoteException e) {
      return null;
    }
  }
   /**
     * This API performs writes of T4T data to Nfcee.
     * @param fileId File Id to which to write
     * @param data data bytes to be written
     * @param length current data length
     * @return number of bytes written if success else negative number of
                error code listed as here .
                -1  STATUS_FAILED
                -2  ERROR_RF_ACTIVATED
                -3  ERROR_MPOS_ON
                -4  ERROR_NFC_NOT_ON
                -5  ERROR_INVALID_FILE_ID
                -6  ERROR_INVALID_LENGTH
                -7  ERROR_CONNECTION_FAILED
                -8  ERROR_EMPTY_PAYLOAD
                -9  ERROR_NDEF_VALIDATION_FAILED
     * <p>Requires {@link   android.Manifest.permission#NFC} permission.
     */
    @RequiresPermission(android.Manifest.permission.NFC)
    public int doWriteT4tData(byte[] fileId, byte[] data, int length) {
      try {
        return sNxpService.doWriteT4tData(fileId, data, length);
      } catch (RemoteException e) {
        e.printStackTrace();
        attemptDeadServiceRecovery(e);
        return -1;
      }
    }

    /**
     * This API performs reading of T4T content of Nfcee.
     * @param fileId : File Id from which to read
     * @return read bytes :-Returns read message if success
     *                      Returns null if failed to read
     *                      Returns 0xFF if file is empty.
     * <p>Requires {@link   android.Manifest.permission#NFC} permission.
     */
    @RequiresPermission(android.Manifest.permission.NFC)
    public byte[] doReadT4tData(byte[] fileId) {
      try {
        return sNxpService.doReadT4tData(fileId);
      } catch (RemoteException e) {
        e.printStackTrace();
        attemptDeadServiceRecovery(e);
        return null;
      }
    }

    /**
     * This API sets the new power configuration to controller dynamically by
	 * following below sequence.
     * 1. Sends RF deactivate command
	 * 2. Sets the new power configuration
	 * 3. Sends RF discover command
	 *
     * @param pwrConfig :    power configuration array with two bytes
     *                       First byte indicates the value length
     *                       Second byte indicates the actual value
     * @return DynamicPowerResult :-Returns SUCCESS, if power configuration set to
     *                       controller successfully.
     *                       Returns VALUE_ALREADY_EXISTS, if given power
     *                       configuration already exist in controller.
     *                       Returns FAILURE, if power configuration set to
     *                       controller fails. Returns null on remote exception.
     * <p>Requires {@link    android.Manifest.permission#NFC} permission.
     */
    @RequiresPermission(android.Manifest.permission.NFC)
    public DynamicPowerResult setDynamicPowerConfig(byte[] pwrConfig) {
      try {
        return sNxpService.setDynamicPowerConfig(pwrConfig);
      } catch (RemoteException e) {
        e.printStackTrace();
        attemptDeadServiceRecovery(e);
        return null;
      }
    }
    /**
     * API for transcive with HID Tag if tag is active
     * before using this api application must register the callback
     * through registerHidTagNotificationCallback and enable the HID
     * tag polling using setHidPollMode only if the HID tag supported
     * by the platform app can check if HID check is supported via
     * isHidSupported API.
     * NOTE : This api should be use only if isHidSupported()
     *        and HID poll is enabled and RF activation
     *        Notification received by application via
     *        HidTagCallback.
	 *
     * @param data :         Data to transceive with hid tag
     * @return byte[] :-     Returns transceive response,
     *                       In case tag is not active or selected
     *                       response 6A82 will be returned
     *                       or if MW transcive failed due to I/O
     *                       it will return 6FFF
     */
    @RequiresPermission(android.Manifest.permission.NFC)
    public synchronized byte[] hidTagTransceive(byte[] data) {
      try {
        return sNxpService.hidTagTransceive(data);
      } catch (RemoteException e) {
        e.printStackTrace();
        attemptDeadServiceRecovery(e);
        return null;
      }
    }

    /**
     * API for register the callback to get the RF notification
     * of HID TAG
     * @param callback :     Implemenated callback object of
     *                       com.nxp.nfc.NxpNfcAdapter.HidTagCallback
     *
     * @param executor :     executor thread on which the callback
     *                       will be trigger.
     * @return boolean :-    Returns true if register successfully,
     *                       otherwise false
     */
    @RequiresPermission(android.Manifest.permission.NFC)
    public boolean registerHidTagNotificationCallback(HidTagCallback callback, Executor executor) {
        if (callback == null || executor == null) {
            Log.e(TAG, " callback or executor can not be null while register callback");
            return false;
        }
        try {
            sNxpService.setHidTagNotificationCallback(mHidTagCallback);
        } catch (RemoteException e) {
            e.printStackTrace();
            attemptDeadServiceRecovery(e);
            return false;
        }
        mHidTagAppCallback = callback;
        mAppExecutor = executor;
        return true;
    }

    /**
     *  API for unregister the callback
     *  registered via registerHidTagNotificationCallback
     *
     */
    @RequiresPermission(android.Manifest.permission.NFC)
    public void unregisterHidTagNotificationCallback() {
        try {
            sNxpService.setHidTagNotificationCallback(null);
        } catch (RemoteException e) {
            e.printStackTrace();
            attemptDeadServiceRecovery(e);
        }
        mAppExecutor = null;
        mHidTagAppCallback = null;
    }

    /**
     *  API to check if HID Tag is supported by platform
     *  NOTE : if this api return false user should not use
     *         any HID API It may cause unknown behaviour
     *  @return boolean : returns true if HID Tag supported
     *                    by platform otherwise false.
     *
     */
    @RequiresPermission(android.Manifest.permission.NFC)
    public synchronized boolean isHidSupported() {
      try {
        return sNxpService.isHidSupported();
      } catch (RemoteException e) {
        e.printStackTrace();
        attemptDeadServiceRecovery(e);
        return false;
      }
    }

    /**
     *  API to enable/disable HID Tag polling if supported
     *  NOTE : This api should be use only if isHidSupported()
     *         returns true
     *  @param enablePoll : to indicate if need to enable
     *                      or disable the HID poll.
     *  @return int : returns 0x00 if success
     *                otherwise failure status codes.
     *
     */
    @RequiresPermission(android.Manifest.permission.NFC)
    public synchronized int setHidPollMode(boolean enablePoll) {
      try {
        return sNxpService.setHidPollMode(enablePoll);
      } catch (RemoteException e) {
        e.printStackTrace();
        attemptDeadServiceRecovery(e);
        return STATUS_UNKWNON_ERROR;
      }
    }

  @RequiresPermission(android.Manifest.permission.NFC)
  public NfcTDAInfo[] discoverTDA(TdaResult tdaResult) {
    try {
      return sNxpTdaService.discoverTDA(tdaResult);
    } catch (RemoteException e) {
      e.printStackTrace();
      attemptDeadServiceRecovery(e);
      return null;
    }
  }

  @RequiresPermission(android.Manifest.permission.NFC)
  public byte openTDA(byte tdaID, boolean standBy, TdaResult tdaResult) {
    byte inValidCid = 0x00;
    try {
      return sNxpTdaService.openTDA(tdaID, standBy, tdaResult);
    } catch (RemoteException e) {
      e.printStackTrace();
      attemptDeadServiceRecovery(e);
      return inValidCid;
    }
  }

  @RequiresPermission(android.Manifest.permission.NFC)
  public byte[] transceive(byte[] in_cmd_data, TdaResult tdaResult) {
    try {
      return sNxpTdaService.transceive(in_cmd_data, tdaResult);
    } catch (RemoteException e) {
      e.printStackTrace();
      attemptDeadServiceRecovery(e);
      return null;
    }
  }

  @RequiresPermission(android.Manifest.permission.NFC)
  public void closeTDA(byte tdaID, boolean standBy, TdaResult tdaResult) {
    try {
      sNxpTdaService.closeTDA(tdaID, standBy, tdaResult);
    } catch (RemoteException e) {
      e.printStackTrace();
      attemptDeadServiceRecovery(e);
    }
    return;
  }

  public interface HidTagCallback {
      void onHidTagNotification(byte[] ntf);
  }
}
