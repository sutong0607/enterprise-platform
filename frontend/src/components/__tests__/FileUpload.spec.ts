import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import type { FileView, UploadProgressView } from '../../types/ops'

const mocks = vi.hoisted(() => ({
  initMultipartUpload: vi.fn(),
  uploadPartRaw: vi.fn(),
  completeUpload: vi.fn(),
  getUploadProgress: vi.fn(),
}))

vi.mock('../../api/files', () => ({
  initMultipartUpload: mocks.initMultipartUpload,
  uploadPartRaw: mocks.uploadPartRaw,
  completeUpload: mocks.completeUpload,
  getUploadProgress: mocks.getUploadProgress,
}))

import FileUpload from '../FileUpload.vue'

const SESSION_KEY = 'ep.file.upload.session'

function fileView(id: string): FileView {
  return {
    id,
    fileName: `${id}.bin`,
    originalName: 'file.bin',
    bucket: 'test',
    objectKey: `files/${id}`,
    url: null,
    fileSize: '10',
    contentType: 'application/octet-stream',
    extension: 'bin',
    sha256: null,
    storageType: 'MEMORY',
    isPublic: 0,
    uploadStatus: 'SUCCESS',
    createdBy: '1',
    createdAt: null,
    updatedAt: null,
  }
}

function mountUpload(props: Record<string, unknown> = {}) {
  return mount(FileUpload, {
    props: { chunkSize: 4, ...props },
    global: { plugins: [ElementPlus] },
  })
}

function makeFile(content: string, name = 'file.bin', lastModified = 1_700_000_000_000): File {
  return new File([content], name, { type: 'application/octet-stream', lastModified })
}

beforeEach(() => {
  mocks.initMultipartUpload.mockReset()
  mocks.uploadPartRaw.mockReset()
  mocks.completeUpload.mockReset()
  mocks.getUploadProgress.mockReset()
  localStorage.clear()
})

describe('FileUpload', () => {
  it('uses sha256 instant upload when the backend reports an existing file (秒传)', async () => {
    mocks.initMultipartUpload.mockResolvedValue({
      instant: true,
      file: fileView('f-instant'),
      uploadId: null,
      fileId: 'f-instant',
      chunkSize: 4,
      totalChunks: 3,
      uploadedParts: [],
    })
    const wrapper = mountUpload()
    await (wrapper.vm as unknown as { uploadFile: (file: File) => Promise<void> }).uploadFile(
      makeFile('abcdefghij'),
    )
    await flushPromises()
    await nextTick()

    expect(mocks.initMultipartUpload).toHaveBeenCalledTimes(1)
    expect(mocks.initMultipartUpload.mock.calls[0][0]).toMatchObject({
      fileName: 'file.bin',
      fileSize: 10,
      contentType: 'application/octet-stream',
      chunkSize: 4,
    })
    expect(mocks.uploadPartRaw).not.toHaveBeenCalled()
    expect(wrapper.emitted('update:modelValue')).toEqual([['f-instant']])
    expect(wrapper.text()).toContain('秒传成功')
  })

  it('uploads all multipart chunks with progress then completes', async () => {
    mocks.initMultipartUpload.mockResolvedValue({
      instant: false,
      file: null,
      uploadId: 'upload-1',
      fileId: 'f-multi',
      chunkSize: 4,
      totalChunks: 3,
      uploadedParts: [],
    })
    mocks.uploadPartRaw.mockImplementation(
      async (
        _uploadId: string,
        partNumber: number,
        _chunk: Blob,
        onProgress?: (n: number) => void,
      ) => {
        onProgress?.((partNumber === 3 ? 2 : 4) * 1024)
        return { partNumber, etag: `etag-${partNumber}`, size: partNumber === 3 ? 2 : 4 }
      },
    )
    mocks.completeUpload.mockResolvedValue({ file: fileView('f-multi') })
    const wrapper = mountUpload()
    await (wrapper.vm as unknown as { uploadFile: (file: File) => Promise<void> }).uploadFile(
      makeFile('abcdefghij'),
    )
    await flushPromises()
    await nextTick()

    expect(mocks.uploadPartRaw).toHaveBeenCalledTimes(3)
    const sizes = mocks.uploadPartRaw.mock.calls.map((call) => (call[2] as Blob).size)
    expect(sizes).toEqual([4, 4, 2])
    expect(mocks.uploadPartRaw.mock.calls.map((call) => call[1])).toEqual([1, 2, 3])
    expect(mocks.completeUpload.mock.calls[0][0]).toBe('upload-1')
    expect(wrapper.emitted('update:modelValue')).toEqual([['f-multi']])
    expect(wrapper.text()).toContain('上传成功')
    expect(localStorage.getItem(SESSION_KEY)).toBeNull()
  })

  it('resumes from uploaded parts and skips parts reported by the progress endpoint', async () => {
    localStorage.setItem(
      SESSION_KEY,
      JSON.stringify({
        uploadId: 'upload-resume',
        fileName: 'resume.bin',
        fileSize: 10,
        lastModified: 1_700_000_000_000,
        chunkSize: 4,
      }),
    )
    const progress: UploadProgressView = {
      uploadId: 'upload-resume',
      mode: 'MULTIPART',
      fileId: 'f-resume',
      originalName: 'resume.bin',
      fileSize: '10',
      contentType: 'application/octet-stream',
      extension: 'bin',
      chunkSize: '4',
      totalChunks: 3,
      status: 'UPLOADING',
      expiresAt: null,
      uploadedParts: [
        { partNumber: 1, etag: 'e1', size: '4' },
        { partNumber: 2, etag: 'e2', size: '4' },
      ],
    }
    mocks.getUploadProgress.mockResolvedValue(progress)
    mocks.uploadPartRaw.mockResolvedValue({ partNumber: 3, etag: 'e3', size: 2 })
    mocks.completeUpload.mockResolvedValue({ file: fileView('f-resume') })
    const wrapper = mountUpload()
    await (wrapper.vm as unknown as { uploadFile: (file: File) => Promise<void> }).uploadFile(
      makeFile('abcdefghij', 'resume.bin'),
    )
    await flushPromises()

    expect(mocks.getUploadProgress).toHaveBeenCalledWith('upload-resume')
    expect(mocks.initMultipartUpload).not.toHaveBeenCalled()
    expect(mocks.uploadPartRaw).toHaveBeenCalledTimes(1)
    expect(mocks.uploadPartRaw.mock.calls[0][1]).toBe(3)
    expect(mocks.completeUpload).toHaveBeenCalledTimes(1)
    expect(wrapper.emitted('update:modelValue')).toEqual([['f-resume']])
  })

  it('rejects a disallowed extension and an oversize file before calling the API', async () => {
    const wrapper = mountUpload({ accept: '.png', maxSize: 5 })
    const upload = (
      wrapper.vm as unknown as { uploadFile: (file: File) => Promise<void> }
    ).uploadFile.bind(wrapper.vm)
    await upload(new File(['hello'], 'notes.txt', { type: 'text/plain' }))
    await upload(new File(['1234567890'], 'big.png', { type: 'image/png' }))
    await flushPromises()

    expect(mocks.initMultipartUpload).not.toHaveBeenCalled()
    expect(wrapper.emitted('update:modelValue')).toBeUndefined()
  })
})
