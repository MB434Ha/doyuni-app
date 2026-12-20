import { App } from '@capacitor/app';
import { PushNotifications } from '@capacitor/push-notifications';
import { Filesystem, Directory } from '@capacitor/filesystem';
import { Share } from '@capacitor/share';
window.NativeBridge = { App, PushNotifications, Filesystem, Directory, Share };
