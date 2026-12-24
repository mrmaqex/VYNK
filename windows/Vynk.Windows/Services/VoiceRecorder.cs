using System;
using System.Threading.Tasks;
using Windows.Media.Capture;
using Windows.Media.MediaProperties;
using Windows.Storage;
using Windows.Storage.Streams;

namespace Vynk.Windows.Services
{
    /// <summary>
    /// Records a short voice note to a WAV file with MediaCapture.
    /// WAV (PCM) plays on Windows 10 Mobile and on the Android app, and the media bucket accepts audio/x-wav.
    /// </summary>
    public sealed class VoiceRecorder : IDisposable
    {
        private MediaCapture _capture;
        private StorageFile _file;

        public async Task StartAsync()
        {
            _capture = new MediaCapture();
            MediaCaptureInitializationSettings settings = new MediaCaptureInitializationSettings();
            settings.StreamingCaptureMode = StreamingCaptureMode.Audio;
            await _capture.InitializeAsync(settings);
            _file = await ApplicationData.Current.TemporaryFolder.CreateFileAsync(
                "vynk_rec_" + Guid.NewGuid().ToString("N") + ".wav", CreationCollisionOption.GenerateUniqueName);
            MediaEncodingProfile profile = MediaEncodingProfile.CreateWav(AudioEncodingQuality.Medium);
            await _capture.StartRecordToStorageFileAsync(profile, _file);
        }

        /// <summary>Stops recording, reads the file and deletes the temporary file.</summary>
        public async Task<byte[]> StopAsync()
        {
            if (_capture == null) return null;
            try { await _capture.StopRecordAsync(); }
            catch { }
            byte[] bytes = null;
            if (_file != null)
            {
                try
                {
                    IBuffer buffer = await FileIO.ReadBufferAsync(_file);
                    bytes = new byte[(int)buffer.Length];
                    if (bytes.Length > 0)
                    {
                        using (DataReader reader = DataReader.FromBuffer(buffer))
                        {
                            reader.ReadBytes(bytes);
                        }
                    }
                }
                catch
                {
                    bytes = null;
                }
                try { await _file.DeleteAsync(); }
                catch { }
                _file = null;
            }
            Dispose();
            return bytes;
        }

        public void Dispose()
        {
            try
            {
                if (_capture != null) _capture.Dispose();
            }
            catch
            {
            }
            _capture = null;
        }
    }
}
